package ru.dedalexeich.polling;

import java.util.List;
import java.util.Map;
import ru.dedalexeich.storage.WriteMode;

public record StartRequest(List<String> sources, Map<String, List<Map<String,String>>> parameters,
                           String format, WriteMode mode) {
    public static final StartRequest DEFAULTS = new StartRequest(null, null, null, null);
}
