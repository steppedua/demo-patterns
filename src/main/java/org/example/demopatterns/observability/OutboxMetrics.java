package org.example.demopatterns.observability;

import io.micrometer.core.instrument.MeterRegistry;
import org.example.demopatterns.outbox.OutboxRepository;
import org.example.demopatterns.shipping.ShipmentRepository;
import org.springframework.stereotype.Component;

@Component
public class OutboxMetrics {
    public OutboxMetrics(
            MeterRegistry registry, OutboxRepository outbox, ShipmentRepository shipments) {
        registry.gauge("demo.outbox.pending", outbox, OutboxRepository::countPending);
        registry.gauge(
                "demo.outbox.oldest.seconds", outbox, OutboxRepository::oldestPendingSeconds);
        registry.gauge("demo.shipments", shipments, ShipmentRepository::count);
    }
}
