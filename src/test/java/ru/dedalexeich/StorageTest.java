package ru.dedalexeich;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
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
    private static final DataRecord FIRST = new DataRecord("auto", Instant.EPOCH, Map.of("limit", "1"),
            List.of(new DataItem("VIN", Map.of("make", "Toyota"))));
    private static final DataRecord SECOND = new DataRecord("exchange", Instant.EPOCH, Map.of(), List.of());
    @TempDir
    Path directory;

    static Stream<Arguments> writeCases() {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        return Stream.of(new JsonDataStorage(mapper), new CsvDataStorage(mapper))
                .flatMap(storage -> Stream.of(
                        Arguments.of(storage, WriteMode.APPEND, "nested/records",
                                List.of(FIRST), List.of(FIRST, SECOND)),
                        Arguments.of(storage, WriteMode.OVERWRITE, "records",
                                List.of(FIRST, SECOND), List.of(SECOND))));
    }

    @ParameterizedTest
    @MethodSource("writeCases")
    void writesToExistingFile(IDataStorage storage, WriteMode mode, String relativePath,
                              List<DataRecord> existing, List<DataRecord> expected) throws IOException {
        Path path = directory.resolve(relativePath);
        storage.write(path, existing, WriteMode.OVERWRITE);
        storage.write(path, List.of(SECOND), mode);
        assertEquals(expected, storage.read(path));
    }
}
