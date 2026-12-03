package ru.dedalexeich.web;

import org.springframework.web.bind.annotation.*;
import ru.dedalexeich.data.DataRecord;
import ru.dedalexeich.polling.PollingScheduler;
import ru.dedalexeich.polling.PollingStatus;
import ru.dedalexeich.polling.StartRequest;

import java.io.IOException;
import java.util.List;

@RestController
public class PollingController {
    private final PollingScheduler scheduler;

    public PollingController(PollingScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @PostMapping("/polling/start")
    public PollingStatus start(@RequestBody(required = false) StartRequest request) {
        return scheduler.start(request == null ? StartRequest.DEFAULTS : request);
    }

    @PostMapping("/polling/stop")
    public PollingStatus stop() {
        return scheduler.stop();
    }

    @GetMapping("/polling/status")
    public PollingStatus status() {
        return scheduler.status();
    }

    @GetMapping("/data")
    public List<DataRecord> data(@RequestParam(name = "source", required = false) String source) throws IOException {
        return scheduler.data(source);
    }
}
