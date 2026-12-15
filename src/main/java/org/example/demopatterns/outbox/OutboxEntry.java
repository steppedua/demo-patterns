package org.example.demopatterns.outbox;

import java.time.Instant;
import java.util.UUID;

public record OutboxEntry(UUID eventId, UUID orderId, Instant createdAt, Instant publishedAt) {}
