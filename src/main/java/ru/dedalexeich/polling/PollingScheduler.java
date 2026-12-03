package ru.dedalexeich.polling;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.ObjectProvider;
import ru.dedalexeich.data.DataRecord;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

@Service
public class PollingScheduler {
    private final ObjectProvider<ScheduledExecutorService> pools;
    private ScheduledExecutorService executor;
    private final PollingService service;
    private final PollingSettings settings;
    private final List<ScheduledFuture<?>> futures = new ArrayList<>();
    private PollingSession session;
    private PollingState state = PollingState.STOPPED;
    private boolean closing;

    public PollingScheduler(ObjectProvider<ScheduledExecutorService> pools, PollingService service, PollingSettings settings) {
        this.pools = pools;
        this.service = service;
        this.settings = settings;
        session = service.plan(settings, StartRequest.DEFAULTS);
    }

    public synchronized PollingStatus start(StartRequest request) {
        if (closing || state != PollingState.STOPPED) {
            throw new IllegalStateException("Polling is already active");
        }
        PollingSession next = service.plan(settings, request);
        executor = pools.getObject();
        try {
            for (PollingTask task : next.tasks) {
                futures.add(executor.scheduleWithFixedDelay(() -> execute(next, task), 0, settings.t(), TimeUnit.SECONDS));
            }
        } catch (RejectedExecutionException e) {
            cancelTimers();
            executor.shutdown();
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
        }
        service.poll(owner, task);
    }

    private void cancelTimers() {
        futures.forEach(future -> future.cancel(false));
        futures.clear();
    }

    public PollingStatus stop() {
        ScheduledExecutorService stoppingPool;
        synchronized (this) {
            if (state == PollingState.STOPPED) {
                return status();
            }
            state = PollingState.STOPPING;
            cancelTimers();
            stoppingPool = executor;
            stoppingPool.shutdown();
        }

        boolean interrupted = false;
        boolean terminated = false;
        while (!terminated) {
            try {
                terminated = stoppingPool.awaitTermination(1, TimeUnit.DAYS);
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        synchronized (this) {
            if (executor == stoppingPool) {
                state = PollingState.STOPPED;
            }
            return status();
        }
    }

    @PreDestroy
    void close() {
        synchronized (this) { closing = true; }
        stop();
    }

    public synchronized PollingStatus status() {
        return new PollingStatus(state, settings.n(), settings.t(),
                state == PollingState.STOPPED ? List.of() : session.tasks, session.format, session.mode);
    }

    public List<DataRecord> data(String source) throws IOException {
        PollingSession current;
        synchronized (this) { current = session; }
        return service.read(current, source);
    }
}
