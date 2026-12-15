package org.example.demopatterns.ordering;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.example.demopatterns.messaging.OrderCreatedEvent;
import org.example.demopatterns.outbox.OutboxMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

class OrderServiceTests {
    @Test
    void storesTheVersionedEventWithTheCreatedOrderIdentity() {
        EntityManager entities = mock(EntityManager.class);
        var mapper = new ObjectMapper();
        var service = new OrderService(entities, mapper);

        var orderId = service.create(false);

        verify(entities).persist(any(Order.class));
        var stored = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(entities).persist(stored.capture());
        var message = stored.getValue();
        assertEquals(orderId, ReflectionTestUtils.getField(message, "orderId"));
        var eventId = (UUID) ReflectionTestUtils.getField(message, "eventId");
        var payload = (String) ReflectionTestUtils.getField(message, "payload");
        assertEquals(
                new OrderCreatedEvent(eventId, orderId, 1),
                mapper.readValue(payload, OrderCreatedEvent.class));
        verify(entities, never()).merge(any());
    }
}
