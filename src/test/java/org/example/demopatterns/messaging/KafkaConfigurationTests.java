package org.example.demopatterns.messaging;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.listener.ListenerExecutionFailedException;

class KafkaConfigurationTests {
    @Test
    void demoDoesNotSkipExceptionsThatSpringNormallyTreatsAsFatal() {
        var handler = new KafkaConfiguration().consumerErrorHandler();
        var record = new ConsumerRecord<>("orders", 0, 0L, "order", "payload");
        var failure =
                new ListenerExecutionFailedException(
                        "Listener failed", new ClassCastException("Invalid event"));
        try {
            // true would mean recovered: the container could advance past this record.
            assertFalse(handler.handleOne(failure, record, null, null));
            assertFalse(handler.handleOne(failure, record, null, null));
        } finally {
            handler.clearThreadState();
        }
    }
}
