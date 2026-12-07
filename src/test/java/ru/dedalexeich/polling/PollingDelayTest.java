package ru.dedalexeich.polling;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import ru.dedalexeich.storage.WriteMode;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class PollingDelayTest {
    @ParameterizedTest
    @CsvSource({"0,0,0", "30,1,29", "3,4,0"})
    void subtractsElapsedTimeSinceResponse(int delay, int elapsedSeconds, int maxRemainingSeconds) {
        PollingSettings settings = new PollingSettings(1, delay, "json", WriteMode.APPEND,
                Map.of("json", Path.of("data.json")), Map.of("meteo", List.of(Map.of())));
        PollingTask task = new PollingTask("meteo", Map.of());
        PollingSession session = new PollingSession(List.of(task), delay, "json", settings.files().get("json"), settings.mode());
        PollingService service = mock(PollingService.class);
        when(service.poll(session, task)).thenAnswer(_ -> System.nanoTime() - TimeUnit.SECONDS.toNanos(elapsedSeconds));
        PollingPlanner planner = mock(PollingPlanner.class);
        when(planner.plan(settings, StartRequest.DEFAULTS)).thenReturn(session);
        ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        doReturn(mock(ScheduledFuture.class)).when(executor).schedule(any(Runnable.class), anyLong(), eq(TimeUnit.NANOSECONDS));
        PollingScheduler scheduler = new PollingScheduler(executor, service, settings, planner);
        scheduler.start(StartRequest.DEFAULTS);
        ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).schedule(action.capture(), eq(0L), eq(TimeUnit.NANOSECONDS));
        clearInvocations(executor);

        action.getValue().run();
        verify(service).poll(session, task);
        ArgumentCaptor<Long> delayNanos = ArgumentCaptor.forClass(Long.class);
        verify(executor).schedule(action.capture(), delayNanos.capture(), eq(TimeUnit.NANOSECONDS));
        long remaining = delayNanos.getValue();
        assertTrue(remaining >= 0 && remaining <= TimeUnit.SECONDS.toNanos(maxRemainingSeconds));
        assertTrue(maxRemainingSeconds == 0 || remaining > 0);

        scheduler.stop();
        action.getValue().run();
        verifyNoMoreInteractions(executor);
        verify(service, times(1)).poll(session, task);
    }
}
