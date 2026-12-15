package org.example.demopatterns.outbox;

import java.util.UUID;

/** Immutable message captured at the original commit, ready for publication or retry. */
public record OutboxPublication(UUID eventId, UUID orderId, String payload) {}
