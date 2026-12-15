package org.example.demopatterns.outbox;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.example.demopatterns.messaging.MessagingProperties;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

class KafkaOutboxPublisherTests {
    @Test
    @SuppressWarnings("unchecked")
    void sendsStoredBytesWithTheAggregateIdAsKey() {
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        UUID orderId = UUID.randomUUID();
        String payload = "{ \"schemaVersion\": 1, \"stored\": true }";
        when(kafka.send("orders", orderId.toString(), payload))
                .thenReturn(CompletableFuture.completedFuture(null));
        var publisher =
                new KafkaOutboxPublisher(
                        kafka, new MessagingProperties("orders", 10, Duration.ofSeconds(7)));

        publisher.publish(orderId, payload);

        verify(kafka).send("orders", orderId.toString(), payload);
    }

    @Test
    @SuppressWarnings("unchecked")
    void missingAckIsNotReportedAsSuccessfulPublication() {
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(new CompletableFuture<>());
        var publisher =
                new KafkaOutboxPublisher(
                        kafka, new MessagingProperties("orders", 10, Duration.ofMillis(1)));

        var failure =
                assertThrows(
                        PublicationException.class,
                        () -> publisher.publish(UUID.randomUUID(), "{}"));
        assertInstanceOf(java.util.concurrent.TimeoutException.class, failure.getCause());
    }

    @Test
    @SuppressWarnings("unchecked")
    void synchronousSendFailuresUseThePublicationErrorContract() {
        for (RuntimeException failure :
                new RuntimeException[] {
                    new org.apache.kafka.common.errors.TimeoutException("metadata unavailable"),
                    new org.springframework.kafka.KafkaException("send failed")
                }) {
            KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
            when(kafka.send(anyString(), anyString(), anyString())).thenThrow(failure);
            var publisher =
                    new KafkaOutboxPublisher(
                            kafka, new MessagingProperties("orders", 10, Duration.ofSeconds(7)));
            UUID orderId = UUID.randomUUID();
            var exception =
                    assertThrows(
                            PublicationException.class, () -> publisher.publish(orderId, "{}"));
            assertSame(failure, exception.getCause());
        }
    }
}
