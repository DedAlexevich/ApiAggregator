package ru.dedalexeich;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import ru.dedalexeich.data.DataItem;
import ru.dedalexeich.data.DataRecord;
import ru.dedalexeich.storage.CsvDataStorage;
import ru.dedalexeich.storage.IDataStorage;
import ru.dedalexeich.storage.JsonDataStorage;
import ru.dedalexeich.storage.WriteMode;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StorageTest {
    private final DataRecord first = new DataRecord("auto", Instant.EPOCH, Map.of("limit", "1"),
            List.of(new DataItem("VIN", Map.of("make", "Toyota"))));
    private final DataRecord second = new DataRecord("exchange", Instant.EPOCH, Map.of(), List.of());
    @TempDir
    Path directory;

    static Stream<IDataStorage> storages() {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        return Stream.of(new JsonDataStorage(mapper), new CsvDataStorage(mapper));
    }

    @ParameterizedTest
    @MethodSource("storages")
    void appendKeepsExistingRecords(IDataStorage storage) throws IOException {
        Path path = directory.resolve("nested/records");
        storage.write(path, List.of(first), WriteMode.OVERWRITE);
        storage.write(path, List.of(second), WriteMode.APPEND);
        assertEquals(List.of(first, second), storage.read(path));
    }

    @ParameterizedTest
    @MethodSource("storages")
    void overwriteReplacesExistingRecords(IDataStorage storage) throws IOException {
        Path path = directory.resolve("records");
        storage.write(path, List.of(first, second), WriteMode.OVERWRITE);
        storage.write(path, List.of(second), WriteMode.OVERWRITE);
        assertEquals(List.of(second), storage.read(path));
    }
}
