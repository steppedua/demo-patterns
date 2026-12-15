package org.example.demopatterns.messaging;

import java.util.Map;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MessagingProperties.class)
public class KafkaConfiguration {
    @Bean
    NewTopic ordersTopic(MessagingProperties properties) {
        return TopicBuilder.name(properties.topic()).partitions(1).replicas(1).build();
    }

    @Bean
    DefaultErrorHandler consumerErrorHandler() {
        // Demo: keep failed records for redelivery instead of skipping business effects.
        // Production: bounded retry, durable DLT and a documented replay procedure.
        var handler =
                new DefaultErrorHandler(new FixedBackOff(1000, FixedBackOff.UNLIMITED_ATTEMPTS));
        // Override the default fatal-exception list: its recoverer would only log and skip.
        handler.setClassifications(Map.of(), true);
        return handler;
    }
}
