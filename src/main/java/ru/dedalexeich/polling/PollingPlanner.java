package ru.dedalexeich.polling;

import org.springframework.stereotype.Component;
import ru.dedalexeich.source.IDataSource;
import ru.dedalexeich.storage.IDataStorage;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Component
public class PollingPlanner {
    private final Map<String, IDataSource> sources;
    private final Map<String, IDataStorage> storages;

    public PollingPlanner(Map<String, IDataSource> sources, Map<String, IDataStorage> storages) {
        this.sources = Map.copyOf(sources);
        this.storages = Map.copyOf(storages);
    }

    private static Map<String, List<Map<String, String>>> validatedOverrides(StartRequest request, List<String> selected) {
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

    private static int delaySeconds(BigDecimal seconds) {
        if (seconds.signum() < 0 || seconds.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
            throw new IllegalArgumentException("t must be between 0 and " + Integer.MAX_VALUE);
        }
        if (seconds.signum() > 0 && seconds.compareTo(BigDecimal.ONE) < 0) {
            return 1;
        }
        return seconds.setScale(0, RoundingMode.CEILING).intValueExact();
    }

    private void addTasks(List<PollingTask> tasks, String name, List<Map<String, String>> sets) {
        if (sets == null || sets.isEmpty()) {
            throw new IllegalArgumentException("Expected parameter sets for " + name);
        }
        for (Map<String, String> params : sets) {
            if (params == null || params.entrySet().stream()
                    .anyMatch(e -> e.getKey().isBlank()
                            || e.getValue() == null || e.getValue().isBlank()
                            || e.getKey().equalsIgnoreCase("access_key")
                            || e.getKey().equalsIgnoreCase("authorization"))) {
                throw new IllegalArgumentException("Invalid query parameters for " + name);
            }
            sources.get(name).validateParameters(params);
            tasks.add(new PollingTask(name, Map.copyOf(params)));
        }
    }

    public PollingSession plan(PollingSettings settings, StartRequest request) {
        int delay = request.t() == null ? settings.t() : delaySeconds(request.t());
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
}
