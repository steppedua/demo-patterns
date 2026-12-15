package org.example.demopatterns.inventory;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.example.demopatterns.observability.StockMetrics;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class StockService {
    private final RestClient client;
    private final StockMetrics metrics;

    public StockService(RestClient stockRestClient, StockMetrics metrics) {
        this.client = stockRestClient;
        this.metrics = metrics;
    }

    @Retry(name = "stock")
    @CircuitBreaker(name = "stock")
    public String fetch() {
        metrics.attempts().increment();
        return client.get()
                .uri("/internal/stock")
                .retrieve()
                .body(String.class);
    }
}
