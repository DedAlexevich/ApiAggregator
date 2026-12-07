package ru.dedalexeich.polling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.dedalexeich.data.DataRecord;
import ru.dedalexeich.source.IDataSource;
import ru.dedalexeich.storage.IDataStorage;
import ru.dedalexeich.storage.WriteMode;

import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

public class PollingService {
    private static final Logger log = LoggerFactory.getLogger(PollingService.class);
    private final Map<String, IDataSource> sources;
    private final Map<String, IDataStorage> storages;

    public PollingService(Map<String, IDataSource> sources, Map<String, IDataStorage> storages) {
        this.sources = Map.copyOf(sources);
        this.storages = Map.copyOf(storages);
    }

    public long poll(PollingSession session, PollingTask task) {
        AtomicReference<Long> responseAt = new AtomicReference<>();
        String result = "ERROR";
        log.info("[START] api={} parameters={}", task.source(), task.parameters());
        try {
            DataRecord record = sources.get(task.source()).fetch(task.parameters(), () -> responseAt.set(System.nanoTime()));
            synchronized (this) {
                storages.get(session.format).write(session.path, List.of(record), session.nextWrite);
                session.nextWrite = WriteMode.APPEND;
            }
            result = "OK items=" + record.items().size();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            result = "INTERRUPTED";
        } catch (HttpTimeoutException e) {
            result = "TIMEOUT";
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            result = e.getClass().getSimpleName();
        } finally {
            responseAt.compareAndSet(null, System.nanoTime());
            log.info("[END] api={} parameters={} result={}", task.source(), task.parameters(), result);
        }
        return responseAt.get();
    }

    public synchronized List<DataRecord> read(PollingSession session, String source) throws IOException {
        if (Files.notExists(session.path)) {
            return List.of();
        }
        List<DataRecord> records = storages.get(session.format).read(session.path);
        return source == null ? records : records.stream().filter(r -> source.equals(r.source())).toList();
    }
}
