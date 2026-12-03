package ru.dedalexeich.polling;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import ru.dedalexeich.data.DataRecord;
import ru.dedalexeich.storage.WriteMode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Service
public class PollingScheduler {
    private final ObjectProvider<ScheduledExecutorService> pools;
    private final PollingService service;
    private final PollingSettings settings;
    private final List<ScheduledFuture<?>> futures = new ArrayList<>();
    private ScheduledExecutorService executor;
    private PollingService.Session session;
    private State state = State.STOPPED;
    private boolean closing;
    public PollingScheduler(ObjectProvider<ScheduledExecutorService> pools, PollingService service, PollingSettings settings) {
        this.pools = pools;
        this.service = service;
        this.settings = settings;
        session = service.plan(settings, StartRequest.DEFAULTS);
    }

    public synchronized Status start(StartRequest request) {
        if (closing || state != State.STOPPED) {
            throw new IllegalStateException("Polling is already active");
        }
        PollingService.Session next = service.plan(settings, request);
        executor = pools.getObject();
        try {
            for (PollingService.Task task : next.tasks) {
                futures.add(executor.scheduleWithFixedDelay(() -> execute(next, task), 0, settings.t(), TimeUnit.SECONDS));
            }
        } catch (RejectedExecutionException e) {
            cancelTimers();
            executor.shutdown();
            throw e;
        }
        session = next;
        state = State.RUNNING;
        return status();
    }

    private void execute(PollingService.Session owner, PollingService.Task task) {
        synchronized (this) {
            if (owner != session || state != State.RUNNING) {
                return;
            }
        }
        service.poll(owner, task);
    }

    private void cancelTimers() {
        futures.forEach(future -> future.cancel(false));
        futures.clear();
    }

    public Status stop() {
        ScheduledExecutorService stoppingPool;
        synchronized (this) {
            if (state == State.STOPPED) {
                return status();
            }
            state = State.STOPPING;
            cancelTimers();
            stoppingPool = executor;
            stoppingPool.shutdown();
        }

        boolean interrupted = false;
        while (!stoppingPool.isTerminated()) {
            try {
                stoppingPool.awaitTermination(1, TimeUnit.DAYS);
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        synchronized (this) {
            if (executor == stoppingPool) {
                state = State.STOPPED;
            }
            return status();
        }
    }

    @PreDestroy
    void close() {
        synchronized (this) {
            closing = true;
        }
        stop();
    }

    public synchronized Status status() {
        return new Status(state, settings.n(), settings.t(),
                state == State.STOPPED ? List.of() : session.tasks, session.format, session.mode);
    }

    public List<DataRecord> data(String source) throws IOException {
        PollingService.Session current;
        synchronized (this) {
            current = session;
        }
        return service.read(current, source);
    }

    public enum State {STOPPED, RUNNING, STOPPING}

    public record Status(State state, int n, int t, List<PollingService.Task> tasks, String format, WriteMode mode) {
    }
}
