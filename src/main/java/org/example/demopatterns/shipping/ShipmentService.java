package org.example.demopatterns.shipping;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.example.demopatterns.messaging.OrderCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShipmentService {
    private static final Logger log = LoggerFactory.getLogger(ShipmentService.class);
    private final ShipmentRepository repository;
    private final InboxRepository inbox;
    private final Counter deliveries;
    private final Counter duplicates;

    public ShipmentService(
            ShipmentRepository repository, InboxRepository inbox, MeterRegistry registry) {
        this.repository = repository;
        this.inbox = inbox;
        this.deliveries = registry.counter("demo.consumer.deliveries");
        this.duplicates = registry.counter("demo.consumer.duplicates");
    }

    @Transactional
    public void handle(OrderCreatedEvent event) {
        deliveries.increment();
        if (inbox.claim(event.eventId()) == 0) {
            duplicates.increment();
            log.info("duplicate_ignored event_id={} order_id={}", event.eventId(), event.orderId());
            return;
        }
        repository.save(new Shipment(event.orderId()));
        log.info("shipment_staged event_id={} order_id={}", event.eventId(), event.orderId());
        // Inbox + effect commit together. Counters measure attempts, not durable commits.
    }
}
