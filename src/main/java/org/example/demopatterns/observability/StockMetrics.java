package org.example.demopatterns.observability;

import io.micrometer.core.instrument.Counter;

public record StockMetrics(Counter calls, Counter attempts, Counter failures, Counter rejected) {}
