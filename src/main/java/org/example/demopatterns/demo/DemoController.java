package org.example.demopatterns.demo;

import java.util.UUID;
import org.example.demopatterns.ordering.OrderService;
import org.example.demopatterns.outbox.OutboxRelay;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** HTTP scenarios for the local teaching stand. */
@RestController
@RequestMapping("/api/demo")
public class DemoController {
    private final DemoSnapshotService snapshots;
    private final OutboxRelay relay;
    private final OrderService orders;
    private final StockDemoService stock;

    public DemoController(
            DemoSnapshotService snapshots,
            OutboxRelay relay,
            OrderService orders,
            StockDemoService stock) {
        this.snapshots = snapshots;
        this.relay = relay;
        this.orders = orders;
        this.stock = stock;
    }

    @GetMapping("/outbox")
    public DemoSnapshot state() {
        return snapshots.read();
    }

    @PostMapping("/relay")
    public PublishResponse publish(@RequestParam(defaultValue = "false") boolean crashAfterAck) {
        Integer published = relay.publish(crashAfterAck);
        return new PublishResponse(published == null ? 0 : published);
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateOrderResponse create(
            @RequestParam(defaultValue = "false") boolean failBeforeCommit) {
        return new CreateOrderResponse(orders.create(failBeforeCommit));
    }

    @PostMapping("/stock")
    public ResponseEntity<StockResult> stock() {
        var result = stock.fetch();
        return ResponseEntity.status(result.success() ? 200 : 503).body(result);
    }

    @PostMapping("/stock/reset")
    public CircuitResponse reset() {
        stock.resetCircuit();
        return new CircuitResponse("CLOSED");
    }

    public record CreateOrderResponse(UUID orderId) {}

    public record PublishResponse(int published) {}

    public record CircuitResponse(String state) {}
}
