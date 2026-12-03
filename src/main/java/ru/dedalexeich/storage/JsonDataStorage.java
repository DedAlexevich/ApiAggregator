package ru.dedalexeich.storage;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import ru.dedalexeich.data.DataRecord;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Component("json")
public class JsonDataStorage implements IDataStorage {
    private final JavaType recordsType;

    private final ObjectMapper objectMapper;

    public JsonDataStorage(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        recordsType = objectMapper.getTypeFactory().constructCollectionType(List.class, DataRecord.class);
    }

    @Override
    public void write(Path path, List<DataRecord> records, WriteMode mode) throws IOException {
        List<DataRecord> result = new ArrayList<>();

        if (mode == WriteMode.APPEND && Files.exists(path) && Files.size(path) > 0) {
            result.addAll(read(path));
        }

        result.addAll(records);

        String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(result);
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(path, json);
    }

    @Override
    public List<DataRecord> read(Path path) throws IOException {
        String json = Files.readString(path, StandardCharsets.UTF_8);

        List<DataRecord> records = objectMapper.readValue(json, recordsType);

        if (records == null) {
            throw new IOException("Expected a JSON array of records");
        }

        return records;
    }
}
