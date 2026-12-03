package ru.dedalexeich.polling;

import org.springframework.boot.context.properties.ConfigurationProperties;
import ru.dedalexeich.storage.WriteMode;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ConfigurationProperties("polling")
public record PollingSettings(int n, int t, String format, WriteMode mode, Map<String, Path> files,
                              Map<String, List<Map<String, String>>> sources) {
    public PollingSettings {
        if (n < 1 || t < 1) {
            throw new IllegalArgumentException("n and t must be positive");
        }
        files = Map.copyOf(files);
        Map<String, List<Map<String, String>>> uniqueSources = new LinkedHashMap<>();
        sources.forEach((name, sets) -> uniqueSources.put(name,
                sets.stream().map(Map::copyOf).distinct().toList()));
        sources = Map.copyOf(uniqueSources);
    }
}
