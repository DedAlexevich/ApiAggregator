package ru.dedalexeich.polling;

import java.util.Map;

public record PollingTask(String source, Map<String, String> parameters) {
}
