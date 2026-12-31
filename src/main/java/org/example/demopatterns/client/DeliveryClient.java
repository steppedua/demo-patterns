package org.example.demopatterns.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import java.util.concurrent.CompletableFuture;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Slf4j
@Component
public class DeliveryClient {
    public record Quote(int price, String currency) {}

    private final RestClient http;
    private final AsyncTaskExecutor executor;

    public DeliveryClient(
            RestClient.Builder builder,
            @Value("${app.delivery.url}") String url,
            AsyncTaskExecutor applicationTaskExecutor) {
        this.http = builder.baseUrl(url).build();
        this.executor = applicationTaskExecutor;
    }

    @TimeLimiter(name = "delivery")
    @Retry(name = "delivery")
    @CircuitBreaker(name = "delivery")
    public CompletableFuture<Quote> quote(String zone) {
        log.info("Delivery quote zone={}", zone);
        return executor.submitCompletable(
                () -> http.get().uri("/quotes/{zone}", zone).retrieve().body(Quote.class));
    }
}
