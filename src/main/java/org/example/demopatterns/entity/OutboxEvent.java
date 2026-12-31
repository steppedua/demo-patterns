package org.example.demopatterns.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {
    @Id private UUID eventId;

    @Column(unique = true, nullable = false)
    private UUID orderId;

    @Column(nullable = false)
    private String payload;

    @CreationTimestamp private Instant createdAt;

    private Instant publishedAt;

    @Version private Long version;

    public OutboxEvent(UUID eventId, UUID orderId, String payload) {
        this.eventId = eventId;
        this.orderId = orderId;
        this.payload = payload;
    }

    public void markPublished() {
        publishedAt = Instant.now();
    }
}
