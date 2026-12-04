package ru.dedalexeich;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import ru.dedalexeich.polling.PollingScheduler;
import ru.dedalexeich.polling.PollingSettings;
import ru.dedalexeich.polling.StartRequest;
import ru.dedalexeich.storage.WriteMode;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class PollingSessionTest {
    @Test
    void configuredQueriesPreserveDuplicatesForSessionPlanning() {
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
        assertEquals(List.of(first, reordered, other), settings.sources().get("meteo"));
        assertEquals(List.of(first), settings.sources().get("another"));
    }

    @Test
    void springClosesPoolWhenContextCloses() throws Exception {
        ScheduledExecutorService pool;
        PollingScheduler scheduler;
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(Main.class)
                .web(WebApplicationType.NONE).run()) {
            scheduler = context.getBean(PollingScheduler.class);
            pool = context.getBean(ScheduledExecutorService.class);
            assertTrue(pool.submit(() -> true).get(2, TimeUnit.SECONDS));
        }
        assertTrue(pool.isTerminated());
        assertThrowsExactly(IllegalStateException.class, () -> scheduler.start(StartRequest.DEFAULTS));
    }
}
