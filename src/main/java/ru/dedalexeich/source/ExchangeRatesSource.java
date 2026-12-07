package ru.dedalexeich.source;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import ru.dedalexeich.data.DataItem;
import ru.dedalexeich.data.DataRecord;
import ru.dedalexeich.net.IHttpGetter;
import ru.dedalexeich.net.QueryUriBuilder;
import ru.dedalexeich.utils.ApiKeys;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component(ExchangeRatesSource.NAME)
public class ExchangeRatesSource implements IDataSource {

    static final String NAME = "exchange";
    private static final String URL = "https://api.exchangeratesapi.io/v1/latest";

    private final IHttpGetter httpClient;
    private final ObjectMapper objectMapper;
    private final ApiKeys apiKeys;

    public ExchangeRatesSource(IHttpGetter httpClient, ObjectMapper objectMapper, ApiKeys apiKeys) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.apiKeys = apiKeys;
    }

    @Override
    public void validateParameters(Map<String, String> parameters) {
        String symbols = parameters.get("symbols");
        if (symbols != null && !symbols.matches("[A-Za-z]{3}(,[A-Za-z]{3})*")) {
            throw new IllegalArgumentException("symbols must contain comma-separated three-letter currency codes");
        }
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public DataRecord fetch(Map<String, String> parameters) throws IOException, InterruptedException {
        return fetch(parameters, () -> {
        });
    }

    @Override
    public DataRecord fetch(Map<String, String> parameters, Runnable onResponse)
            throws IOException, InterruptedException {
        JsonNode root = requestData(parameters, onResponse);
        validateResponse(root);
        List<DataItem> items = getUsefulDataItems(root);

        return new DataRecord(getName(), Instant.now(), parameters, items);
    }

    private JsonNode requestData(Map<String, String> parameters, Runnable onResponse)
            throws IOException, InterruptedException {
        if (parameters.containsKey("access_key")) {
            throw new IllegalArgumentException("Configure the API key through the environment or .env");
        }

        Map<String, String> query = new HashMap<>(parameters);
        query.put("access_key", apiKeys.get("EXCHANGE_RATES_API_KEY"));

        URI uri = QueryUriBuilder.build(URL, query);
        String json = httpClient.get(uri, Map.of());

        onResponse.run();
        return objectMapper.readTree(json);
    }

    private void validateResponse(JsonNode root) throws IOException {
        if (root == null || !root.isObject()) {
            throw new IOException("Expected an ExchangeRates JSON object");
        }

        if (!root.path("success").asBoolean(false)) {
            JsonNode codeNode = root.path("error").path("code");
            String code = codeNode.asText();
            throw new IOException("ExchangeRates API error, code: " + code);
        }

        if (!root.path("base").isTextual() || !root.path("date").isTextual()
                || !root.path("rates").isObject()) {
            throw new IOException("Invalid ExchangeRates response structure");
        }
    }

    private List<DataItem> getUsefulDataItems(JsonNode root) throws IOException {

        String base = root.path("base").asText();
        String date = root.path("date").asText();

        List<DataItem> items = new ArrayList<>();

        for (Map.Entry<String, JsonNode> field : root.path("rates").properties()) {
            items.add(toDataItem(base, field.getKey(), field.getValue(), date));
        }

        return items;
    }

    private DataItem toDataItem(String base, String quote, JsonNode rate, String date) throws IOException {

        if (!rate.isNumber()) {
            throw new IOException("ExchangeRates response contains a non-numeric rate");
        }

        Map<String, String> attributes = Map.of("base", base, "quote", quote, "rate", rate.asText(),
                "rateDate", date);

        return new DataItem(base + "/" + quote, attributes);
    }
}
