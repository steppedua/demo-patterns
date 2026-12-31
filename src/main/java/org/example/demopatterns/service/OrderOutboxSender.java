package org.example.demopatterns.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.example.demopatterns.config.OutboxProperties;
import org.example.demopatterns.dto.OutboxCompletedEvent;
import org.example.demopatterns.entity.OutboxEvent;
import org.example.demopatterns.repository.OutboxRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderOutboxSender {
    private final OutboxRepository outbox;
    private final OutboxProperties properties;
    private final KafkaTemplate<String, String> kafka;
    private final ApplicationEventPublisher eventPublisher;
    private final OutboxMetrics metrics;

    @Transactional
    public void withSkipLocked() {
        var limit = Limit.of(properties.batchSize());
        sendBatch(outbox.findLockedByPublishedAtIsNullOrderByCreatedAtAscEventIdAsc(limit));
    }

    @SchedulerLock(name = "outbox")
    public void withShedLock() {
        var limit = Limit.of(properties.batchSize());
        sendBatch(outbox.findByPublishedAtIsNullOrderByCreatedAtAscEventIdAsc(limit));
    }

    private void sendBatch(List<OutboxEvent> events) {
        if (events.isEmpty()) {
            return;
        }

        var futures = new ArrayList<CompletableFuture<OutboxEvent>>(events.size());
        for (var event : events) {
            try {
                futures.add(send(event));
            } catch (KafkaException | org.apache.kafka.common.KafkaException e) {
                metrics.failures.increment();
                // send() может упасть до возврата future. Дожидаемся уже начатых отправок.
                log.warn("Outbox pending eventId={} reason={}", event.getEventId(), e.getMessage());
                break;
            }
        }

        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
        var sent = futures.stream().map(CompletableFuture::join).filter(Objects::nonNull).toList();
        if (!sent.isEmpty()) {
            sent.forEach(OutboxEvent::markPublished);
            outbox.saveAll(sent);
            eventPublisher.publishEvent(new OutboxCompletedEvent(sent.size()));
        }
    }

    private CompletableFuture<OutboxEvent> send(OutboxEvent event) {
        var orderId = event.getOrderId().toString();
        var eventId = event.getEventId();
        return kafka.send(properties.topic(), orderId, event.getPayload())
                .handle(
                        (result, error) -> {
                            if (error != null) {
                                metrics.failures.increment();
                                log.warn(
                                        "Outbox pending orderId={} eventId={} reason={}",
                                        orderId,
                                        eventId,
                                        error.getMessage());
                                return null;
                            }
                            log.info("Kafka ACK orderId={} eventId={}", orderId, eventId);
                            return event;
                        });
    }

    @Scheduled(fixedDelayString = "${app.outbox.clean-delay}")
    @SchedulerLock(name = "outbox-clean")
    @Transactional
    public void cleanOrderOutbox() {
        var cutoff = Instant.now().minus(properties.ttl());
        var expired =
                outbox.findByPublishedAtBeforeOrderByPublishedAt(
                        cutoff, Limit.of(properties.batchSize()));
        if (!expired.isEmpty()) {
            outbox.deleteAllByIdInBatch(expired.stream().map(OutboxEvent::getEventId).toList());
            log.info("Outbox removed={}", expired.size());
        }
    }
}
