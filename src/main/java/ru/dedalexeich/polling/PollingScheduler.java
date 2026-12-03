package ru.dedalexeich.polling;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;
import ru.dedalexeich.data.DataRecord;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Service
public class PollingScheduler implements AutoCloseable {
    private final ScheduledExecutorService executor;
    private final PollingService service;
    private final PollingSettings settings;
    private final List<ScheduledFuture<?>> futures = new ArrayList<>();
    private PollingSession session;
    private PollingState state = PollingState.STOPPED;
    private int activePolls;
    private boolean closing;

    public PollingScheduler(ScheduledExecutorService executor, PollingService service, PollingSettings settings) {
        this.executor = executor;
        this.service = service;
        this.settings = settings;
        session = service.plan(settings, StartRequest.DEFAULTS);
    }

    public synchronized PollingStatus start(StartRequest request) {
        if (closing || state != PollingState.STOPPED) {
            throw new IllegalStateException("Polling is already active");
        }
        PollingSession next = service.plan(settings, request);
        try {
            for (PollingTask task : next.tasks) {
                futures.add(executor.scheduleWithFixedDelay(() -> execute(next, task), 0, settings.t(), TimeUnit.SECONDS));
            }
        } catch (RejectedExecutionException e) {
            cancelTimers();
            throw e;
        }
        session = next;
        state = PollingState.RUNNING;
        return status();
    }

    private void execute(PollingSession owner, PollingTask task) {
        synchronized (this) {
            if (owner != session || state != PollingState.RUNNING) {
                return;
            }
            activePolls++;
        }
        try {
            service.poll(owner, task);
        } finally {
            synchronized (this) {
                activePolls--;
                if (activePolls == 0) {
                    notifyAll();
                }
            }
        }
    }

    private void cancelTimers() {
        futures.forEach(future -> future.cancel(false));
        futures.clear();
    }

    public synchronized PollingStatus stop() {
        if (state == PollingState.STOPPED) {
            return status();
        }
        PollingSession stoppingSession = session;
        if (state == PollingState.RUNNING) {
            state = PollingState.STOPPING;
            cancelTimers();
        }

        boolean interrupted = false;
        while (session == stoppingSession && activePolls > 0) {
            try {
                wait();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (session == stoppingSession) {
            state = PollingState.STOPPED;
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        return status();
    }

    @Override
    public void close() {
        synchronized (this) {
            closing = true;
        }
        stop();
    }

    public synchronized PollingStatus status() {
        return new PollingStatus(state, settings.n(), settings.t(),
                state == PollingState.STOPPED ? List.of() : session.tasks, session.format, session.mode);
    }

    public List<DataRecord> data(String source) throws IOException {
        PollingSession current;
        synchronized (this) {
            current = session;
        }
        return service.read(current, source);
    }
}
