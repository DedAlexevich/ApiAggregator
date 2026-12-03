package ru.dedalexeich;

import org.junit.jupiter.api.Test;
import ru.dedalexeich.net.ApiHttpClient;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ApiHttpClientTest {
    @Test
    void preservesTimeoutTypeForCaller() throws IOException, InterruptedException {
        HttpClient client = mock(HttpClient.class);
        HttpTimeoutException timeout = new HttpConnectTimeoutException("simulated timeout");
        when(client.send(any(), any())).thenThrow(timeout);
        ApiHttpClient http = new ApiHttpClient(client);

        assertSame(timeout, assertThrows(HttpTimeoutException.class,
                () -> http.get(URI.create("https://example.com"), Map.of())));
    }
}
