package ru.dedalexeich.polling;

import ru.dedalexeich.storage.WriteMode;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record StartRequest(List<String> sources, Map<String, List<Map<String, String>>> parameters,
                           String format, WriteMode mode, BigDecimal t) {
    public static final StartRequest DEFAULTS = new StartRequest(null, null, null, null, null);
}
