package ru.dedalexeich.polling;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.dedalexeich.data.DataRecord;
import ru.dedalexeich.source.IDataSource;
import ru.dedalexeich.storage.JsonDataStorage;
import ru.dedalexeich.storage.WriteMode;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PollingWriteTest {
    private final IDataSource source = mock(IDataSource.class);
    private final PollingTask task = new PollingTask("meteo", Map.of());
    private final DataRecord current = new DataRecord("meteo", Instant.EPOCH, Map.of(), List.of());
    private final DataRecord old = new DataRecord("old", Instant.EPOCH, Map.of(), List.of());
    @TempDir
    Path directory;
    private PollingPlanner planner;
    private PollingService service;
    private PollingSettings settings;

    @BeforeEach
    void prepareExistingFile() throws Exception {
        JsonDataStorage storage = new JsonDataStorage(new ObjectMapper().registerModule(new JavaTimeModule()));
        Path file = directory.resolve("saved.json");
        storage.write(file, List.of(old), WriteMode.OVERWRITE);
        planner = new PollingPlanner(Map.of("meteo", source), Map.of("json", storage));
        service = new PollingService(Map.of("meteo", source), Map.of("json", storage));
        settings = new PollingSettings(1, 1, "json", WriteMode.OVERWRITE,
                Map.of("json", file), Map.of("meteo", List.of(Map.of())));
        when(source.fetch(eq(task.parameters()), any(Runnable.class))).thenReturn(current);
    }

    @Test
    void failedPollPreservesFileUntilFirstSuccessfulOverwrite() throws Exception {
        when(source.fetch(eq(task.parameters()), any(Runnable.class))).thenThrow(new IOException("offline")).thenReturn(current);
        PollingSession session = planner.plan(settings, StartRequest.DEFAULTS);
        service.poll(session, task);
        assertEquals(List.of(old), service.read(session, null));
        service.poll(session, task);
        assertEquals(List.of(current), service.read(session, null));
    }

    @Test
    void laterSuccessInOverwriteSessionAppends() throws IOException {
        PollingSession session = planner.plan(settings, StartRequest.DEFAULTS);
        service.poll(session, task);
        service.poll(session, task);
        assertEquals(List.of(current, current), service.read(session, null));
    }

    @Test
    void newAppendSessionPreservesPreviousSession() throws IOException {
        PollingSession first = planner.plan(settings, StartRequest.DEFAULTS);
        service.poll(first, task);
        PollingSession second = planner.plan(settings, new StartRequest(null, null, null, WriteMode.APPEND, null));
        service.poll(second, task);
        assertEquals(List.of(current, current), service.read(second, null));
    }
}
