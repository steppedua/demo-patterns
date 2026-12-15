package org.example.demopatterns.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox", schema = "ordering")
public class OutboxMessage {
    @Id
    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "payload", nullable = false, updatable = false, columnDefinition = "text")
    private String payload;

    @Column(name = "published_at")
    private Instant publishedAt;

    protected OutboxMessage() {}

    public OutboxMessage(UUID eventId, UUID orderId, String payload) {
        this.eventId = eventId;
        this.orderId = orderId;
        this.payload = payload;
        this.createdAt = Instant.now();
    }
}
