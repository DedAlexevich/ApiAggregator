package ru.dedalexeich.polling;

import org.springframework.boot.context.properties.ConfigurationProperties;
import ru.dedalexeich.storage.WriteMode;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ConfigurationProperties("polling")
public record PollingSettings(int n, int t, String format, WriteMode mode,
                              Map<String, Path> files, Map<String, List<Map<String, String>>> sources) {
    public PollingSettings {
        if (n < 1 || t < 0) {
            throw new IllegalArgumentException("n must be positive and t must be non-negative");
        }
        files = Map.copyOf(files);
        Map<String, List<Map<String, String>>> copiedSources = new LinkedHashMap<>();
        sources.forEach((name, sets) -> copiedSources.put(name,
                sets.stream().map(Map::copyOf).toList()));
        sources = Map.copyOf(copiedSources);
    }
}
