package org.example.demopatterns.demo;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.example.demopatterns.ordering.OrderRepository;
import org.example.demopatterns.outbox.OutboxRepository;
import org.example.demopatterns.shipping.InboxRepository;
import org.example.demopatterns.shipping.ShipmentRepository;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Teaching-only read use case. Business services must not query another context's tables. */
@Service
public class DemoSnapshotService {
    private final OrderRepository orders;
    private final OutboxRepository outbox;
    private final InboxRepository inbox;
    private final ShipmentRepository shipments;
    private final Counter duplicates;

    public DemoSnapshotService(
            OrderRepository orders,
            OutboxRepository outbox,
            InboxRepository inbox,
            ShipmentRepository shipments,
            MeterRegistry registry) {
        this.orders = orders;
        this.outbox = outbox;
        this.inbox = inbox;
        this.shipments = shipments;
        this.duplicates = registry.counter("demo.consumer.duplicates");
    }

    // Multiple SELECTs must not mix state before and after a concurrent consumer commit.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DemoSnapshot read() {
        return new DemoSnapshot(
                orders.count(),
                outbox.countPending(),
                outbox.oldestPendingSeconds(),
                inbox.count(),
                shipments.count(),
                outbox.findRecent(Limit.of(20)),
                duplicates.count());
    }
}
