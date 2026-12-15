package org.example.demopatterns.messaging;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("demo.messaging")
public record MessagingProperties(String topic, int batchSize, Duration publishTimeout) {
    public MessagingProperties {
        if (batchSize < 1 || publishTimeout == null || publishTimeout.toMillis() < 1) {
            throw new IllegalArgumentException("Positive batch size and publish timeout required");
        }
    }
}
