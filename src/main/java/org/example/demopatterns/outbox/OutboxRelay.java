package org.example.demopatterns.outbox;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.example.demopatterns.messaging.MessagingProperties;
import org.example.demopatterns.shared.InjectedFailureException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

@Service
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private final OutboxRepository repository;
    private final KafkaOutboxPublisher publisher;
    private final MessagingProperties properties;
    private final Counter published;
    private final Counter failures;

    public OutboxRelay(
            OutboxRepository repository,
            KafkaOutboxPublisher publisher,
            MessagingProperties properties,
            MeterRegistry registry) {
        this.repository = repository;
        this.publisher = publisher;
        this.properties = properties;
        this.published = registry.counter("demo.outbox.published");
        this.failures = registry.counter("demo.outbox.failures");
    }

    /** Entry point for the scheduler and demo HTTP endpoint, outside business transactions. */
    @SchedulerLock(name = "outboxRelay", lockAtMostFor = "${demo.messaging.lock-at-most-for:3m}")
    public Integer publish(boolean crashAfterAck) {
        var pending = repository.findPending(Limit.of(properties.batchSize()));
        for (var event : pending) {
            publishOne(event, crashAfterAck);
        }
        return pending.size();
    }

    private void publishOne(OutboxPublication event, boolean crashAfterAck) {
        try {
            publisher.publish(event.orderId(), event.payload());
            if (crashAfterAck) {
                throw new InjectedFailureException("Injected crash after Kafka ACK before DB mark");
            }
            if (repository.markPublished(event.eventId()) != 1) {
                throw new PublicationException(
                        "Outbox event was not marked published: " + event.eventId());
            }
            published.increment();
            log.info("outbox_published event_id={} order_id={}", event.eventId(), event.orderId());
        } catch (RuntimeException exception) {
            failures.increment();
            log.warn("outbox_failed event_id={} cause={}", event.eventId(), exception.toString());
            throw exception;
        }
    }
}
