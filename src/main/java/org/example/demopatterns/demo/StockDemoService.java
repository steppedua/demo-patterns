package org.example.demopatterns.demo;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.example.demopatterns.inventory.StockService;
import org.example.demopatterns.observability.StockMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

/** Diagnostic response for the talk; failures propagate from the actual stock client. */
@Service
public class StockDemoService {
    private static final Logger log = LoggerFactory.getLogger(StockDemoService.class);
    private final StockService stock;
    private final CircuitBreaker breaker;
    private final StockMetrics metrics;

    public StockDemoService(
            StockService stock, CircuitBreakerRegistry registry, StockMetrics metrics) {
        this.stock = stock;
        this.breaker = registry.circuitBreaker("stock");
        this.metrics = metrics;
    }

    public StockResult fetch() {
        metrics.calls().increment();
        long start = System.nanoTime();
        boolean success = false;
        String result;
        try {
            result = stock.fetch();
            success = true;
        } catch (RestClientException | CallNotPermittedException exception) {
            metrics.failures().increment();
            if (exception instanceof CallNotPermittedException) metrics.rejected().increment();
            result = exception.getClass().getSimpleName();
        }
        log.info("stock_call result={} state={}", result, breaker.getState());
        return new StockResult(
                success,
                result,
                breaker.getState().name(),
                (System.nanoTime() - start) / 1_000_000);
    }

    public void resetCircuit() {
        breaker.reset();
    }
}
