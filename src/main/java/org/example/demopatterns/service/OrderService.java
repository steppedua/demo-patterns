package org.example.demopatterns.service;

import java.lang.reflect.Method;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.example.demopatterns.dto.OrderCreated;
import org.example.demopatterns.entity.Order;
import org.example.demopatterns.entity.OutboxEvent;
import org.example.demopatterns.repository.DeliveryRepository;
import org.example.demopatterns.repository.OrderRepository;
import org.example.demopatterns.repository.OutboxRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.resilience.retry.MethodRetryPredicate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final OrderRepository orders;
    private final OutboxRepository outbox;
    private final DeliveryRepository deliveries;
    private final JsonMapper json;

    // Если два POST одновременно вставили один ключ, повтор прочитает победивший заказ.
    @Retryable(predicate = DuplicateOrderKey.class, maxRetries = 1, delay = 0)
    @Transactional
    public UUID create(String key, String sku, int quantity) {
        var existing = orders.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            var order = existing.get();
            if (!order.getSku().equals(sku) || order.getQuantity() != quantity) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Idempotency-Key already used");
            }
            return order.getId();
        }

        var order = orders.save(new Order(key, sku, quantity));
        var event = new OrderCreated(order.getEventId(), order.getId(), sku, quantity);
        outbox.save(
                new OutboxEvent(event.eventId(), order.getId(), json.writeValueAsString(event)));
        return order.getId();
    }

    static class DuplicateOrderKey implements MethodRetryPredicate {
        @Override
        public boolean shouldRetry(Method method, Throwable failure) {
            return failure.getCause() instanceof ConstraintViolationException violation
                    && "orders_idempotency_key_key".equals(violation.getConstraintName());
        }
    }

    public record Status(UUID orderId, UUID eventId, boolean published, boolean delivered) {}

    @Transactional(readOnly = true)
    public Status status(UUID id) {
        var order =
                orders.findById(id)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        // Очистка удаляет только подтверждённые события. Их идентификаторы остаются в заказах.
        boolean pending = outbox.existsByEventIdAndPublishedAtIsNull(order.getEventId());
        return new Status(id, order.getEventId(), !pending, deliveries.existsById(id));
    }
}
