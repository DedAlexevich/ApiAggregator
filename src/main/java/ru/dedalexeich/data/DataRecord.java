package ru.dedalexeich.data;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record DataRecord(String source, Instant fetchedAt, Map<String, String> parameters, List<DataItem> items) {
    public DataRecord {
        Objects.requireNonNull(fetchedAt, "fetchedAt");
        parameters = Map.copyOf(parameters);
        items = List.copyOf(items);
    }
}