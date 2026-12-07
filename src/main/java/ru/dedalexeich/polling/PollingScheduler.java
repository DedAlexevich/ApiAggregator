package ru.dedalexeich.polling;

import org.springframework.stereotype.Service;
import ru.dedalexeich.data.DataRecord;

import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Service
public class PollingScheduler implements AutoCloseable {
    private final ScheduledExecutorService executor;
    private final PollingPlanner planner;
    private final PollingService service;
    private final PollingSettings settings;
    private final Map<PollingTask, ScheduledFuture<?>> futures = new IdentityHashMap<>();
    private PollingSession session;
    private PollingState state = PollingState.STOPPED;
    private int activePolls;
    private boolean closing;

    public PollingScheduler(ScheduledExecutorService executor, PollingService service, PollingSettings settings, PollingPlanner planner) {
        this.planner = planner;
        this.executor = executor;
        this.service = service;
        this.settings = settings;
        session = planner.plan(settings, StartRequest.DEFAULTS);
    }

    public synchronized PollingStatus start(StartRequest request) {
        if (closing || state != PollingState.STOPPED) {
            throw new IllegalStateException("Polling is already active");
        }
        PollingSession next = planner.plan(settings, request);
        try {
            for (PollingTask task : next.tasks) {
                schedule(next, task, 0);
            }
        } catch (RejectedExecutionException e) {
            cancelTimers();
            throw e;
        }
        session = next;
        state = PollingState.RUNNING;
        return status();
    }

    private void schedule(PollingSession owner, PollingTask task, long delayNanos) {
        futures.put(task, executor.schedule(() -> execute(owner, task), delayNanos, TimeUnit.NANOSECONDS));
    }

    private void execute(PollingSession owner, PollingTask task) {
        synchronized (this) {
            if (owner != session || state != PollingState.RUNNING) {
                return;
            }
            activePolls++;
        }
        try {
            long responseAt = service.poll(owner, task);
            synchronized (this) {
                if (owner == session && state == PollingState.RUNNING && !closing) {
                    long elapsed = System.nanoTime() - responseAt;
                    long delay = Math.max(0, TimeUnit.SECONDS.toNanos(owner.delay) - elapsed);
                    schedule(owner, task, delay);
                }
            }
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
        futures.values().forEach(future -> future.cancel(false));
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
        return new PollingStatus(state, settings.n(), session.delay,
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
