package ru.dedalexeich.utils;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Properties;

public final class ApiKeys {
    private final Properties values;

    public ApiKeys(Path envFile) throws IOException {
        values = load(envFile);
    }

    private static Properties load(Path envFile) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(envFile)) {
            properties.load(reader);
        } catch (NoSuchFileException e) {
            return properties;
        }
        return properties;
    }

    public String get(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            value = values.getProperty(name);
        }
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("API key is missing: " + name);
        }
        return value.trim();
    }
}
