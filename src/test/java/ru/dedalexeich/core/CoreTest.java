package ru.dedalexeich.core;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import ru.dedalexeich.data.DataRecord;
import ru.dedalexeich.net.IHttpGetter;
import ru.dedalexeich.source.AutoDevSource;
import ru.dedalexeich.source.ExchangeRatesSource;
import ru.dedalexeich.source.IDataSource;
import ru.dedalexeich.source.OpenMeteoMarineSource;
import ru.dedalexeich.utils.ApiKeys;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoreTest {
    private static final String MARINE_FORECAST = """
            {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[2]}}
            """;

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final ApiKeys keys = mock(ApiKeys.class);
    private final IHttpGetter http = mock(IHttpGetter.class);

    static Stream<Arguments> invalidResponses() {
        Function<CoreTest, IDataSource> marine = test -> new OpenMeteoMarineSource(test.http, test.mapper);
        Function<CoreTest, IDataSource> car = test -> new AutoDevSource(test.http, test.mapper, test.keys);
        Function<CoreTest, IDataSource> rates = test -> new ExchangeRatesSource(test.http, test.mapper, test.keys);
        return Stream.of(
                Arguments.of("misaligned marine arrays", marine,
                        """
                                {"latitude":43,"longitude":5,"hourly":{"time":["10:00"],"wave_height":[]}}
                                """),
                Arguments.of("car without VIN", car, "{\"data\":[{}]}"),
                Arguments.of("exchange API error", rates, "{\"success\":false,\"error\":{\"code\":101}}"));
    }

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
    void mapsMarineForecast() throws Exception {
        when(http.get(any(), anyMap())).thenReturn(MARINE_FORECAST);
        Runnable onResponse = mock(Runnable.class);
        DataRecord marine = new OpenMeteoMarineSource(http, mapper)
                .fetch(Map.of("hourly", "wave_height"), onResponse);
        org.mockito.InOrder order = inOrder(http, onResponse);
        order.verify(http).get(any(), anyMap());
        order.verify(onResponse).run();
        assertEquals(2, marine.items().size());
        assertEquals("2", marine.items().getLast().attributes().get("waveHeight"));
    }

    @Test
    void mapsCarAndSendsBearerHeader() throws Exception {
        when(keys.get("AUTO_DEV_API_KEY")).thenReturn("test");
        when(http.get(any(), anyMap())).thenReturn("""
                {"data":[{"vehicle":{"vin":"vin123","make":"Toyota"},"retailListing":{"price":100}}]}
                """);
        DataRecord car = new AutoDevSource(http, mapper, keys).fetch(Map.of("vehicle.make", "A&B"));
        assertEquals("vin123", car.items().getFirst().id());
        assertEquals("100", car.items().getFirst().attributes().get("price"));
        verify(http).get(argThat(uri -> uri.getRawQuery().contains("A%26B")),
                eq(Map.of("Authorization", "Bearer test")));
    }

    @Test
    void mapsExchangeRateWithoutSavingKey() throws Exception {
        when(keys.get("EXCHANGE_RATES_API_KEY")).thenReturn("rates-test");
        when(http.get(any(), anyMap())).thenReturn("""
                {"success":true,"base":"EUR","date":"2026-01-15","rates":{"USD":1.1}}
                """);
        DataRecord rates = new ExchangeRatesSource(http, mapper, keys).fetch(Map.of("symbols", "USD"));
        assertEquals("EUR/USD", rates.items().getFirst().id());
        assertFalse(rates.parameters().containsKey("access_key"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidResponses")
    void rejectsInvalidResponse(String scenario, Function<CoreTest, IDataSource> createSource, String response)
            throws IOException, InterruptedException {
        when(keys.get("AUTO_DEV_API_KEY")).thenReturn("test");
        when(keys.get("EXCHANGE_RATES_API_KEY")).thenReturn("rates-test");
        when(http.get(any(), anyMap())).thenReturn(response);
        IDataSource source = createSource.apply(this);
        assertThrows(IOException.class, () -> source.fetch(Map.of()));
    }
}
