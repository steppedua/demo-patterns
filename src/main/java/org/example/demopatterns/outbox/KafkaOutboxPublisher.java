package org.example.demopatterns.outbox;

import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.example.demopatterns.messaging.MessagingProperties;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class KafkaOutboxPublisher {
    private final KafkaTemplate<String, String> kafka;
    private final MessagingProperties properties;

    public KafkaOutboxPublisher(
            KafkaTemplate<String, String> kafka, MessagingProperties properties) {
        this.kafka = kafka;
        this.properties = properties;
    }

    public void publish(UUID orderId, String payload) {
        try {
            kafka.send(properties.topic(), orderId.toString(), payload)
                    .get(properties.publishTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new PublicationException("Publication interrupted", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new PublicationException("Kafka did not acknowledge publication", exception);
        } catch (org.springframework.kafka.KafkaException
                | org.apache.kafka.common.KafkaException exception) {
            // send can fail before returning a future (for example, missing broker metadata).
            throw new PublicationException("Kafka publication could not be confirmed", exception);
        }
    }
}
