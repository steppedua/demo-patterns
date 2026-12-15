package org.example.demopatterns.inventory;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.http.HttpClient;
import org.example.demopatterns.observability.StockMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(StockProperties.class)
public class StockConfiguration {
    private static final Logger log = LoggerFactory.getLogger(StockConfiguration.class);

    @Bean
    RestClient stockRestClient(RestClient.Builder builder, StockProperties properties) {
        var transport =
                new JdkClientHttpRequestFactory(
                        HttpClient.newBuilder()
                                .connectTimeout(properties.connectTimeout())
                                .build());
        transport.setReadTimeout(properties.readTimeout());
        return builder.baseUrl(properties.baseUrl()).requestFactory(transport).build();
    }

    @Bean
    StockMetrics stockMetrics(
            MeterRegistry registry,
            CircuitBreakerRegistry breakers,
            RetryRegistry retriesRegistry) {
        var breaker = breakers.circuitBreaker("stock");
        var retry = retriesRegistry.retry("stock");
        var retries = registry.counter("demo.stock.retries");
        retry.getEventPublisher().onRetry(event -> retries.increment());
        registry.gauge(
                "demo.stock.circuit",
                breaker,
                cb ->
                        switch (cb.getState()) {
                            case CLOSED -> 0;
                            case OPEN -> 1;
                            case HALF_OPEN -> 2;
                            default -> 3;
                        });
        breaker.getEventPublisher()
                .onStateTransition(
                        event -> log.info("circuit_transition {}", event.getStateTransition()));
        return new StockMetrics(
                registry.counter("demo.stock.logical"), registry.counter("demo.stock.attempts"),
                registry.counter("demo.stock.failures"), registry.counter("demo.stock.rejected"));
    }
}
