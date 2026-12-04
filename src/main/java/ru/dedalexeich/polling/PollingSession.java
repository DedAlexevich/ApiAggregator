package ru.dedalexeich.polling;

import ru.dedalexeich.storage.WriteMode;

import java.nio.file.Path;
import java.util.List;

public final class PollingSession {
    final List<PollingTask> tasks;
    final int delay;
    final String format;
    final Path path;
    final WriteMode mode;
    WriteMode nextWrite;

    PollingSession(List<PollingTask> tasks, int delay, String format, Path path, WriteMode mode) {
        this.tasks = List.copyOf(tasks);
        this.delay = delay;
        this.format = format;
        this.path = path;
        this.mode = mode;
        nextWrite = mode;
    }
}
