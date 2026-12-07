package ru.dedalexeich.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ru.dedalexeich.net.IHttpGetter;
import ru.dedalexeich.polling.PollingScheduler;
import ru.dedalexeich.polling.PollingState;

import java.net.http.HttpTimeoutException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PollingWebTest {
    @TempDir
    static Path directory;
    @Autowired
    MockMvc mvc;
    @Autowired
    PollingScheduler scheduler;
    @Autowired
    ScheduledExecutorService executor;
    @MockitoBean
    IHttpGetter http;

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registry) {
        registry.add("polling.files.json", () -> directory.resolve("data.json").toString());
        registry.add("polling.files.csv", () -> directory.resolve("data.csv").toString());
        registry.add("polling.t", () -> 1);
        registry.add("polling.n", () -> 2);
    }

    @AfterEach
    void stopSession() {
        scheduler.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"format\":\"xml\"}", "{\"mode\":\"bad\"}", "{\"sources\":[]}",
            "{\"sources\":[\"bad\"]}", "{\"sources\":[\"meteo\",\"meteo\"]}",
            "{\"t\":-1}", "{\"sources\":[\"meteo\"],\"parameters\":{\"auto\":[{}]}}",
            "{\"parameters\":{\"exchange\":[{\"access_key\":\"x\"}]}}", "{\"unknown\":1}",
            "{\"t\":-0.5}",
            "{\"t\":2147483647.01}",
            "{\"parameters\":{\"meteo\":[{\"latitude\":\"abc\",\"longitude\":\"1\",\"hourly\":\"wave_height\"}]}}",
            "{\"parameters\":{\"meteo\":[{\"latitude\":\"1\",\"longitude\":\"181\",\"hourly\":\"wave_height\"}]}}",
            "{\"parameters\":{\"meteo\":[{}]}}",
            "{\"parameters\":{\"auto\":[{\"limit\":\"-1\"}]}}",
            "{\"parameters\":{\"exchange\":[{\"symbols\":\"USD,\"}]}}"})
    void rejectsInvalidStartRequest(String invalid) throws Exception {
        mvc.perform(post("/polling/start").contentType("application/json").content(invalid))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(http);
        assertEquals(PollingState.STOPPED, scheduler.status().state());
    }

    @ParameterizedTest
    @CsvSource({"0,0,2", "10,10,1", "0.001,1,1", "1.01,2,1", "2.0,2,1"})
    void schedulesIdenticalRequestsUsingSessionDelay(String requested, int delay, int expectedTasks) throws Exception {
        when(http.get(any(), anyMap())).thenReturn("""
                {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[]}}
                """);
        String body = """
                {"sources":["meteo"],"parameters":{"meteo":[{"latitude":"1","longitude":"2","hourly":"wave_height"},
                 {"hourly":"wave_height","longitude":"2","latitude":"1"}]},"t":%s}
                """.formatted(requested);
        mvc.perform(post("/polling/start").contentType("application/json").content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.t").value(delay))
                .andExpect(jsonPath("$.tasks.length()").value(expectedTasks));
    }

    @Test
    void reportsStoppedBeforeStart() throws Exception {
        mvc.perform(get("/polling/status")).andExpect(jsonPath("$.state").value("STOPPED"));
    }

    @Test
    void startsSixConfiguredTasksByDefault() throws Exception {
        when(http.get(any(), anyMap())).thenReturn("""
                {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[]}}
                """);
        mvc.perform(post("/polling/start")).andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.length()").value(6)).andExpect(jsonPath("$.n").value(2));
    }

    @Test
    void rejectsSecondStartDuringPolling() throws Exception {
        when(http.get(any(), anyMap())).thenReturn("""
                {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[]}}
                """);
        mvc.perform(post("/polling/start")).andExpect(status().isOk());
        mvc.perform(post("/polling/start")).andExpect(status().isConflict());
    }

    @Test
    void stopReturnsStoppedState() throws Exception {
        when(http.get(any(), anyMap())).thenReturn("""
                {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[]}}
                """);
        mvc.perform(post("/polling/start")).andExpect(status().isOk());
        mvc.perform(post("/polling/stop")).andExpect(jsonPath("$.state").value("STOPPED"));
    }

    @Test
    void startsAgainWithTheSameExecutorAfterStop() throws Exception {
        when(http.get(any(), anyMap())).thenReturn("""
                {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[]}}
                """);
        String request = """
                {"sources":["meteo"],"parameters":{"meteo":[{"latitude":"1","longitude":"2","hourly":"wave_height"}]}}
                """;
        mvc.perform(post("/polling/start").contentType("application/json").content(request))
                .andExpect(status().isOk());
        await().untilAsserted(() -> verify(http, atLeastOnce()).get(any(), anyMap()));
        mvc.perform(post("/polling/stop")).andExpect(jsonPath("$.state").value("STOPPED"));
        assertFalse(executor.isShutdown());

        clearInvocations(http);
        mvc.perform(post("/polling/start").contentType("application/json").content(request))
                .andExpect(status().isOk());
        await().untilAsserted(() -> verify(http, atLeastOnce()).get(any(), anyMap()));
    }

    @Test
    void stopDrainsWorkersAndWritesEachCompletedRecordOnce() throws Exception {
        CountDownLatch entered = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        when(http.get(any(), anyMap())).thenAnswer(_ -> {
            calls.incrementAndGet();
            entered.countDown();
            if (!release.await(8, SECONDS)) {
                throw new AssertionError("worker was not released");
            }
            return """
                    {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[]}}
                    """;
        });
        String body = """
                {"sources":["meteo"],"parameters":{"meteo":[{"latitude":"1","longitude":"2","hourly":"wave_height"},{"latitude":"2","longitude":"2","hourly":"wave_height"},{"latitude":"3","longitude":"2","hourly":"wave_height"}]},
                 "format":"csv","mode":"overwrite"}
                """;
        try {
            mvc.perform(post("/polling/start").contentType("application/json").content(body))
                    .andExpect(jsonPath("$.tasks.length()").value(3));
            assertTrue(entered.await(5, SECONDS));
            CompletableFuture<Void> stopping = CompletableFuture.runAsync(scheduler::stop);
            await().atMost(Duration.ofSeconds(4)).until(() -> scheduler.status().state() == PollingState.STOPPING);
            assertFalse(stopping.isDone());
            assertEquals(2, calls.get());
            release.countDown();
            stopping.get(5, SECONDS);
        } finally {
            release.countDown();
        }
        assertEquals(2, calls.get());
        mvc.perform(get("/data").param("source", "meteo")).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/data").param("source", "auto")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void failedPollRepeatsAfterDelayMeasuredFromCompletion() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AtomicLong finished = new AtomicLong();
        AtomicLong gap = new AtomicLong();
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        when(http.get(any(), anyMap())).thenAnswer(_ -> {
            if (calls.incrementAndGet() == 1) {
                firstStarted.countDown();
                if (!releaseFirst.await(5, SECONDS)) {
                    throw new AssertionError("worker was not released");
                }
                finished.set(System.nanoTime());
                throw new HttpTimeoutException("simulated timeout");
            }
            gap.compareAndSet(0, System.nanoTime() - finished.get());
            return """
                    {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[]}}
                    """;
        });
        try {
            mvc.perform(post("/polling/start").contentType("application/json").content("""
                    {"sources":["meteo"],"parameters":{"meteo":[{"latitude":"1","longitude":"2","hourly":"wave_height"}]},"mode":"overwrite"}
                    """)).andExpect(status().isOk());
            assertTrue(firstStarted.await(5, SECONDS));
        } finally {
            releaseFirst.countDown();
        }
        await().atMost(Duration.ofSeconds(6)).until(() -> gap.get() > 0);
        scheduler.stop();
        assertTrue(gap.get() >= SECONDS.toNanos(1));
        mvc.perform(get("/data")).andExpect(jsonPath("$[0].source").value("meteo"));
    }
}
