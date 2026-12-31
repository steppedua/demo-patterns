package org.example.demopatterns.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import org.example.demopatterns.dto.OutboxCompletedEvent;
import org.example.demopatterns.repository.DeliveryRepository;
import org.example.demopatterns.repository.OutboxRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class OutboxMetrics {
    private final Counter published;
    final Counter failures;
    final Counter received;
    final Counter duplicates;
    final Counter skipped;

    public OutboxMetrics(
            MeterRegistry registry, OutboxRepository outbox, DeliveryRepository deliveries) {
        published = registry.counter("outbox.published");
        failures = registry.counter("outbox.failures");
        received = registry.counter("inbox.received");
        duplicates = registry.counter("inbox.duplicates");
        skipped = registry.counter("inbox.skipped");
        registry.gauge("outbox.pending", outbox, OutboxRepository::countByPublishedAtIsNull);
        registry.gauge("outbox.oldest.seconds", outbox, OutboxMetrics::oldestSeconds);
        registry.gauge("deliveries.count", deliveries, DeliveryRepository::count);
    }

    private static long oldestSeconds(OutboxRepository outbox) {
        return outbox.findFirstByPublishedAtIsNullOrderByCreatedAtAsc()
                .map(event -> Duration.between(event.getCreatedAt(), Instant.now()).toSeconds())
                .orElse(0L);
    }

    // В режиме ShedLock транзакция saveAll уже завершилась к моменту публикации события.
    @TransactionalEventListener(fallbackExecution = true)
    public void countPublished(OutboxCompletedEvent event) {
        published.increment(event.count());
    }
}
