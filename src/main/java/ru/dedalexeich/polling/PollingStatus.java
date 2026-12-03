package ru.dedalexeich.polling;

import ru.dedalexeich.storage.WriteMode;

import java.util.List;

public record PollingStatus(PollingState state, int n, int t, List<PollingTask> tasks, String format, WriteMode mode) {
}
