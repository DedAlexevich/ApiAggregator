package ru.dedalexeich.polling;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import ru.dedalexeich.storage.WriteMode;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.mockito.Mockito.*;

class PollingDelayTest {
    @ParameterizedTest
    @ValueSource(ints = {0, 3})
    void schedulesNextPollAfterCompletionWithConfiguredDelay(int delay) {
        PollingSettings settings = new PollingSettings(1, delay, "json", WriteMode.APPEND,
                Map.of("json", Path.of("data.json")), Map.of("meteo", List.of(Map.of())));
        PollingTask task = new PollingTask("meteo", Map.of());
        PollingSession session = new PollingSession(List.of(task), delay, "json", settings.files().get("json"), settings.mode());
        PollingService service = mock(PollingService.class);
        PollingPlanner planner = mock(PollingPlanner.class);
        when(planner.plan(settings, StartRequest.DEFAULTS)).thenReturn(session);
        ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        doReturn(mock(ScheduledFuture.class)).when(executor).schedule(any(Runnable.class), anyLong(), eq(TimeUnit.SECONDS));
        PollingScheduler scheduler = new PollingScheduler(executor, service, settings, planner);
        scheduler.start(StartRequest.DEFAULTS);
        ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).schedule(action.capture(), eq(0L), eq(TimeUnit.SECONDS));
        clearInvocations(executor);

        action.getValue().run();
        verify(service).poll(session, task);
        verify(executor).schedule(action.capture(), eq((long) delay), eq(TimeUnit.SECONDS));

        scheduler.stop();
        action.getValue().run();
        verifyNoMoreInteractions(executor);
        verify(service, times(1)).poll(session, task);
    }
}
