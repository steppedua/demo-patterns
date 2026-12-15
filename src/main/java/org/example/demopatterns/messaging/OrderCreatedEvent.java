package org.example.demopatterns.messaging;

import java.util.UUID;

/** Versioned integration contract; deliberately separate from persistence records. */
public record OrderCreatedEvent(UUID eventId, UUID orderId, int schemaVersion) {
    public OrderCreatedEvent {
        if (eventId == null || orderId == null || schemaVersion != 1) {
            throw new IllegalArgumentException("Unsupported or invalid OrderCreated event");
        }
    }
}
