package org.example.demopatterns.config;

import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.outbox")
public record OutboxProperties(
        Strategy strategy, String topic, @Positive int batchSize, Duration ttl) {
    public enum Strategy {
        SKIP_LOCKED,
        SHEDLOCK
    }
}
