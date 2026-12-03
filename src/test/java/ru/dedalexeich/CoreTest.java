package ru.dedalexeich;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.dedalexeich.data.DataRecord;
import ru.dedalexeich.net.IHttpGetter;
import ru.dedalexeich.source.AutoDevSource;
import ru.dedalexeich.source.ExchangeRatesSource;
import ru.dedalexeich.source.OpenMeteoMarineSource;
import ru.dedalexeich.storage.CsvDataStorage;
import ru.dedalexeich.storage.IDataStorage;
import ru.dedalexeich.storage.JsonDataStorage;
import ru.dedalexeich.storage.WriteMode;
import ru.dedalexeich.utils.ApiKeys;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoreTest {
    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final ApiKeys keys = mock(ApiKeys.class);
    private final IHttpGetter http = mock(IHttpGetter.class);

    @Test
    void readsOptionalKeyFileOnce(@TempDir Path directory) throws IOException {
        Path file = directory.resolve(".env");
        String name = "TEST_" + UUID.randomUUID();
        ApiKeys withoutFile = new ApiKeys(file);
        assertThrows(IllegalStateException.class, () -> withoutFile.get(name));
        Files.writeString(file, name + "=first");
        ApiKeys loaded = new ApiKeys(file);
        Files.writeString(file, name + "=second");
        assertEquals("first", loaded.get(name));
        Files.delete(file);
        assertEquals("first", loaded.get(name));
    }

    @Test
    void mapsThreeDifferentResponsesAndKeepsCredentialsOutOfRecords(@TempDir Path directory) throws Exception {
        when(keys.get("AUTO_DEV_API_KEY")).thenReturn("test");
        when(keys.get("EXCHANGE_RATES_API_KEY")).thenReturn("rates-test");
        when(http.get(any(), anyMap())).thenReturn(
                """
                        {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[2]}}
                        """,
                """
                        {"data":[{"vehicle":{"vin":"vin123","make":"Toyota"},"retailListing":{"price":100}}]}
                        """,
                """
                        {"success":true,"base":"EUR","date":"2026-01-15","rates":{"USD":1.1}}
                        """);
        DataRecord marine = new OpenMeteoMarineSource(http, mapper).fetch(Map.of("hourly", "wave_height"));
        DataRecord car = new AutoDevSource(http, mapper, keys).fetch(Map.of("vehicle.make", "A&B"));
        DataRecord rates = new ExchangeRatesSource(http, mapper, keys).fetch(Map.of("symbols", "USD"));
        assertEquals(2, marine.items().size());
        assertEquals("2", marine.items().getLast().attributes().get("waveHeight"));
        assertEquals("vin123", car.items().getFirst().id());
        assertEquals("100", car.items().getFirst().attributes().get("price"));
        assertEquals("EUR/USD", rates.items().getFirst().id());
        assertFalse(rates.parameters().containsKey("access_key"));
        verify(http).get(argThat(uri -> uri.getRawQuery().contains("A%26B")),
                eq(Map.of("Authorization", "Bearer test")));

        for (IDataStorage storage : List.of(new JsonDataStorage(mapper), new CsvDataStorage(mapper))) {
            Path path = directory.resolve(storage.getClass().getSimpleName()).resolve("records");
            storage.write(path, List.of(marine, car), WriteMode.OVERWRITE);
            storage.write(path, List.of(rates), WriteMode.APPEND);
            assertEquals(List.of(marine, car, rates), storage.read(path));
            storage.write(path, List.of(car), WriteMode.OVERWRITE);
            assertEquals(List.of(car), storage.read(path));
        }
    }

    @Test
    void rejectsMalformedProviderResponses() throws Exception {
        when(keys.get("AUTO_DEV_API_KEY")).thenReturn("test");
        when(keys.get("EXCHANGE_RATES_API_KEY")).thenReturn("rates-test");
        when(http.get(any(), anyMap())).thenReturn(
                """
                        {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[]}}
                        """, "{\"data\":[{}]}", "{\"success\":false,\"error\":{\"code\":101}}");
        assertThrows(IOException.class, () -> new OpenMeteoMarineSource(http, mapper).fetch(Map.of()));
        assertThrows(IOException.class, () -> new AutoDevSource(http, mapper, keys).fetch(Map.of()));
        assertThrows(IOException.class, () -> new ExchangeRatesSource(http, mapper, keys).fetch(Map.of()));
    }
}
