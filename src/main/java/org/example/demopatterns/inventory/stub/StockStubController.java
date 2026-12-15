package org.example.demopatterns.inventory.stub;

import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Controllable remote dependency, co-located for a small Docker teaching setup. */
@RestController
public class StockStubController {
    private static final Logger log = LoggerFactory.getLogger(StockStubController.class);
    private volatile Scenario scenario = new Scenario(new AtomicInteger(), 0, 503);

    @PostMapping("/api/demo/stock/scenario")
    public ScenarioResponse configure(
            @RequestParam(defaultValue = "0") int failures,
            @RequestParam(defaultValue = "0") int delayMs,
            @RequestParam(defaultValue = "503") int status) {
        if (failures < 0
                || failures > 10000
                || delayMs < 0
                || delayMs > 3000
                || (status != 503 && status != 400)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "failures=0..10000, delayMs=0..3000, status=400|503");
        }
        scenario = new Scenario(new AtomicInteger(failures), delayMs, status);
        return new ScenarioResponse(failures, delayMs, status);
    }

    @GetMapping("/internal/stock")
    public ResponseEntity<String> stock() throws InterruptedException {
        Scenario current = scenario;
        if (current.delayMs() > 0) {
            Thread.sleep(current.delayMs());
        }
        int code =
                current.remaining().getAndUpdate(n -> Math.max(0, n - 1)) > 0
                        ? current.status()
                        : 200;
        log.info("stock_response status={} delay_ms={}", code, current.delayMs());
        return ResponseEntity.status(code).body(code == 200 ? "AVAILABLE" : "Injected failure");
    }

    private record Scenario(AtomicInteger remaining, int delayMs, int status) {}

    public record ScenarioResponse(int failures, int delayMs, int status) {}
}
