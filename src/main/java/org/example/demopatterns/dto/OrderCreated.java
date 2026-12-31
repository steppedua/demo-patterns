package org.example.demopatterns.dto;

import java.util.UUID;

public record OrderCreated(UUID eventId, UUID orderId, String sku, int quantity) {}
