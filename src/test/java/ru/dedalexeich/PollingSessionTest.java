package ru.dedalexeich;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.dedalexeich.data.DataRecord;
import ru.dedalexeich.net.IHttpGetter;
import ru.dedalexeich.polling.PollingService;
import ru.dedalexeich.polling.PollingSettings;
import ru.dedalexeich.polling.StartRequest;
import ru.dedalexeich.source.OpenMeteoMarineSource;
import ru.dedalexeich.storage.JsonDataStorage;
import ru.dedalexeich.storage.WriteMode;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class PollingSessionTest {
    @Test
    void identicalConfiguredQueriesCountOncePerSource() {
        Map<String, String> first = new LinkedHashMap<>();
        first.put("latitude", "1");
        first.put("longitude", "2");
        Map<String, String> reordered = new LinkedHashMap<>();
        reordered.put("longitude", "2");
        reordered.put("latitude", "1");
        Map<String, String> other = Map.of("latitude", "3");
        PollingSettings settings = new PollingSettings(2, 60, "json", WriteMode.APPEND,
                Map.of("json", Path.of("data.json")),
                Map.of("meteo", List.of(first, reordered, other), "another", List.of(first)));
        assertEquals(List.of(first, other), settings.sources().get("meteo"));
        assertEquals(List.of(first), settings.sources().get("another"));
    }

    @Test
    void overwriteWaitsForFirstSuccessAndAppendPreservesEarlierSession(@TempDir Path directory) throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        IHttpGetter http = mock(IHttpGetter.class);
        when(http.get(any(), anyMap())).thenThrow(new IOException("offline"))
                .thenReturn(PollingWebTest.RESPONSE);
        JsonDataStorage storage = new JsonDataStorage(mapper);
        Path file = directory.resolve("saved.json");
        DataRecord old = new DataRecord("old", Instant.EPOCH, Map.of(), List.of());
        storage.write(file, List.of(old), WriteMode.OVERWRITE);
        PollingService service = new PollingService(Map.of("meteo", new OpenMeteoMarineSource(http, mapper)),
                Map.of("json", storage));
        PollingSettings settings = new PollingSettings(1, 1, "json", WriteMode.OVERWRITE,
                Map.of("json", file), Map.of("meteo", List.of(Map.of())));
        PollingService.Task task = new PollingService.Task("meteo", Map.of());
        PollingService.Session first = service.plan(settings, StartRequest.DEFAULTS);
        service.poll(first, task);
        assertEquals(List.of(old), service.read(first, null));
        service.poll(first, task);
        service.poll(first, task);
        assertEquals(2, service.read(first, "meteo").size());
        assertTrue(service.read(first, "old").isEmpty());
        PollingService.Session second = service.plan(settings, new StartRequest(null, null, null, WriteMode.APPEND));
        service.poll(second, task);
        assertEquals(3, service.read(second, "meteo").size());
    }

    @Test
    void springOwnedPoolTerminatesAfterClose() throws Exception {
        PollingSettings settings = new PollingSettings(1, 1, "json", WriteMode.APPEND,
                Map.of("json", Path.of("data.json")), Map.of());
        ScheduledExecutorService pool = new AppConfiguration().pollingExecutor(settings);
        try (pool) {
            assertTrue(pool.submit(() -> true).get(2, TimeUnit.SECONDS));
        }
        assertTrue(pool.isTerminated());
    }
}
