package org.example.demopatterns.demo;

import java.util.List;
import org.example.demopatterns.outbox.OutboxEntry;

/** DB fields share a snapshot; duplicateAttempts is a separate, non-durable JVM metric. */
public record DemoSnapshot(
        long orders,
        long pending,
        double oldestSeconds,
        long inboxReceipts,
        long shipments,
        List<OutboxEntry> events,
        double duplicateAttempts) {}
