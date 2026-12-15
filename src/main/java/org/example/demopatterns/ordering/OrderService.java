package org.example.demopatterns.ordering;

import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.example.demopatterns.messaging.OrderCreatedEvent;
import org.example.demopatterns.outbox.OutboxMessage;
import org.example.demopatterns.shared.InjectedFailureException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private final EntityManager entities;
    private final ObjectMapper mapper;

    public OrderService(EntityManager entities, ObjectMapper mapper) {
        this.entities = entities;
        this.mapper = mapper;
    }

    /** The order and the event belong to the same local transaction. */
    @Transactional
    public UUID create(boolean failBeforeCommit) {
        UUID orderId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        String payload = mapper.writeValueAsString(new OrderCreatedEvent(eventId, orderId, 1));
        // Assigned IDs: persist explicitly creates rows; save() would choose merge().
        entities.persist(new Order(orderId));
        entities.persist(new OutboxMessage(eventId, orderId, payload));
        if (failBeforeCommit) {
            throw new InjectedFailureException("Injected failure before commit");
        }
        log.info("order_staged order_id={} event_id={}", orderId, eventId);
        return orderId;
    }
}
