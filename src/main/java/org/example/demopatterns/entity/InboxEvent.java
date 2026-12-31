package org.example.demopatterns.entity;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "inbox_events")
public class InboxEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String consumer;

    @Column(nullable = false)
    private UUID eventId;

    public InboxEvent(String consumer, UUID eventId) {
        this.consumer = consumer;
        this.eventId = eventId;
    }
}
