package org.example.demopatterns.entity;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "orders")
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(unique = true, nullable = false, length = 128)
    private String idempotencyKey;

    @Column(nullable = false, updatable = false)
    private UUID eventId;

    @Column(nullable = false, length = 100)
    private String sku;

    @Column(nullable = false)
    private int quantity;

    public Order(String key, String sku, int quantity) {
        this.idempotencyKey = key;
        this.eventId = UUID.randomUUID();
        this.sku = sku;
        this.quantity = quantity;
    }
}
