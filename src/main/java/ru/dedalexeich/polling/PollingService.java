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
import java.util.*;

public class PollingService {
    private static final Logger log = LoggerFactory.getLogger(PollingService.class);
    private final Map<String, IDataSource> sources;
    private final Map<String, IDataStorage> storages;

    public PollingService(Map<String, IDataSource> sources, Map<String, IDataStorage> storages) {
        this.sources = Map.copyOf(sources);
        this.storages = Map.copyOf(storages);
    }

    private static void addTasks(List<PollingTask> tasks, String name, List<Map<String, String>> sets) {
        if (sets == null || sets.isEmpty()) {
            throw new IllegalArgumentException("Expected parameter sets for " + name);
        }
        for (Map<String, String> params : sets) {
            if (params == null || params.entrySet().stream().anyMatch(e ->
                    e.getKey().isBlank() || e.getValue() == null || e.getValue().isBlank()
                            || e.getKey().equalsIgnoreCase("access_key") || e.getKey().equalsIgnoreCase("authorization"))) {
                throw new IllegalArgumentException("Invalid query parameters for " + name);
            }
            tasks.add(new PollingTask(name, Map.copyOf(params)));
        }
    }

    private static Map<String, List<Map<String, String>>> validatedOverrides(
            StartRequest request, List<String> selected) {
        Set<String> selectedNames = new HashSet<>(selected);
        if (selectedNames.isEmpty() || selectedNames.size() != selected.size()) {
            throw new IllegalArgumentException("Expected a nonempty list of distinct sources");
        }
        Map<String, List<Map<String, String>>> overrides = request.parameters() == null ? Map.of() : request.parameters();
        if (!selectedNames.containsAll(overrides.keySet())) {
            throw new IllegalArgumentException("Parameters supplied for unselected sources");
        }
        return overrides;
    }

    public PollingSession plan(PollingSettings settings, StartRequest request) {
        int delay = request.t() == null ? settings.t() : request.t();
        if (delay < 0) {
            throw new IllegalArgumentException("t must be non-negative");
        }
        String format = request.format() == null ? settings.format() : request.format();
        if (!storages.containsKey(format) || !settings.files().containsKey(format)) {
            throw new IllegalArgumentException("Unknown format: " + format);
        }
        List<String> selected = request.sources() == null ? List.copyOf(settings.sources().keySet()) : request.sources();
        Map<String, List<Map<String, String>>> overrides = validatedOverrides(request, selected);
        List<PollingTask> tasks = new ArrayList<>();
        for (String name : selected) {
            if (name == null || !sources.containsKey(name)) {
                throw new IllegalArgumentException("Unknown source: " + name);
            }
            List<Map<String, String>> sets = overrides.getOrDefault(name, settings.sources().get(name));
            addTasks(tasks, name, sets);
        }
        return new PollingSession(delay == 0 ? tasks : tasks.stream().distinct().toList(), delay, format, settings.files().get(format),
                request.mode() == null ? settings.mode() : request.mode());
    }

    public void poll(PollingSession session, PollingTask task) {
        String result = "ERROR";
        log.info("[START] api={} parameters={}", task.source(), task.parameters());
        try {
            DataRecord record = sources.get(task.source()).fetch(task.parameters());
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
            log.info("[END] api={} parameters={} result={}", task.source(), task.parameters(), result);
        }
    }

    public synchronized List<DataRecord> read(PollingSession session, String source) throws IOException {
        if (Files.notExists(session.path)) {
            return List.of();
        }
        List<DataRecord> records = storages.get(session.format).read(session.path);
        return source == null ? records : records.stream().filter(r -> source.equals(r.source())).toList();
    }
}
