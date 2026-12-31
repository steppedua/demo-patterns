package org.example.demopatterns.service;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class DeliveryMetrics {
    public DeliveryMetrics(
            MeterRegistry metrics, CircuitBreakerRegistry breakers, RetryRegistry retries) {
        var breaker = breakers.circuitBreaker("delivery");
        metrics.gauge("delivery.circuit.state", breaker, b -> b.getState().getOrder());
        metrics.gauge(
                "delivery.circuit.threshold",
                breaker,
                b -> b.getCircuitBreakerConfig().getFailureRateThreshold());
        metrics.gauge(
                "delivery.circuit.minimum.calls",
                breaker,
                b -> b.getCircuitBreakerConfig().getMinimumNumberOfCalls());

        // Между опросами Prometheus цепь может успеть пройти HALF_OPEN и закрыться.
        for (String transition :
                List.of(
                        "CLOSED_TO_OPEN",
                        "OPEN_TO_HALF_OPEN",
                        "HALF_OPEN_TO_CLOSED",
                        "HALF_OPEN_TO_OPEN")) {
            metrics.counter("delivery.circuit.transitions", "transition", transition);
        }
        breaker.getEventPublisher()
                .onStateTransition(
                        event -> {
                            String transition = event.getStateTransition().name();
                            metrics.counter(
                                            "delivery.circuit.transitions",
                                            "transition",
                                            transition)
                                    .increment();
                            log.info("Circuit Breaker delivery transition={}", transition);
                        });

        var retryCount = metrics.counter("delivery.retries");
        retries.retry("delivery")
                .getEventPublisher()
                .onRetry(
                        event -> {
                            retryCount.increment();
                            log.info(
                                    "Retry delivery attempt={} wait={}",
                                    event.getNumberOfRetryAttempts(),
                                    event.getWaitInterval());
                        });
    }
}
