package org.example.demopatterns.shipping;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "shipments", schema = "shipping")
public class Shipment implements Persistable<UUID> {
    @Id
    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // Assigned UUIDs otherwise make Spring Data choose merge(), hiding duplicate creates.
    @Transient private boolean newEntity = true;

    @PostLoad
    @PostPersist
    private void markPersisted() {
        newEntity = false;
    }

    @Override
    public UUID getId() {
        return orderId;
    }

    @Override
    @Transient
    public boolean isNew() {
        return newEntity;
    }

    protected Shipment() {}

    public Shipment(UUID orderId) {
        this.orderId = orderId;
        this.createdAt = Instant.now();
    }
}
