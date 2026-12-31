package org.example.demopatterns.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.demopatterns.dto.OrderCreated;
import org.example.demopatterns.entity.Delivery;
import org.example.demopatterns.entity.InboxEvent;
import org.example.demopatterns.repository.DeliveryRepository;
import org.example.demopatterns.repository.InboxRepository;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeliveryService {
    private final InboxRepository inbox;
    private final DeliveryRepository deliveries;
    private final TransactionTemplate transactions;
    private final OutboxMetrics metrics;

    @KafkaListener(topics = "${app.outbox.topic}")
    public void handle(
            OrderCreated event,
            @Header(KafkaHeaders.GROUP_ID) String consumer,
            Acknowledgment ack) {
        metrics.received.increment();
        try {
            transactions.executeWithoutResult(status -> createDelivery(event, consumer));
        } catch (RuntimeException e) {
            metrics.skipped.increment();
            log.error(
                    "Skipping failed OrderCreated consumer={} orderId={} eventId={}",
                    consumer,
                    event.orderId(),
                    event.eventId(),
                    e);
        }
        // Подтверждаем и после отката, чтобы ошибка не блокировала раздел Kafka.
        ack.acknowledge();
    }

    private void createDelivery(OrderCreated event, String consumer) {
        if (inbox.existsByConsumerAndEventId(consumer, event.eventId())) {
            metrics.duplicates.increment();
            log.info("Inbox duplicate eventId={}", event.eventId());
            return;
        }
        inbox.save(new InboxEvent(consumer, event.eventId()));
        deliveries.save(new Delivery(event.orderId()));
        log.info("Inbox processing orderId={} eventId={}", event.orderId(), event.eventId());
    }
}
