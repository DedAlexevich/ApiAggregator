package ru.dedalexeich;

import org.junit.jupiter.api.Test;
import ru.dedalexeich.polling.PollingSettings;
import ru.dedalexeich.storage.WriteMode;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void springOwnedPoolTerminatesAfterClose() throws ExecutionException, InterruptedException, TimeoutException {
        PollingSettings settings = new PollingSettings(1, 1, "json", WriteMode.APPEND,
                Map.of("json", Path.of("data.json")), Map.of());
        ScheduledExecutorService pool = new AppConfiguration().pollingExecutor(settings);
        try (pool) {
            assertTrue(pool.submit(() -> true).get(2, TimeUnit.SECONDS));
        }
        assertTrue(pool.isTerminated());
    }
}
