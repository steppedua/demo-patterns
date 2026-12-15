package org.example.demopatterns.outbox;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.example.demopatterns.messaging.MessagingProperties;
import org.example.demopatterns.shared.InjectedFailureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Limit;

class OutboxRelayTests {
    OutboxRepository repository = mock(OutboxRepository.class);
    KafkaOutboxPublisher publisher = mock(KafkaOutboxPublisher.class);
    OutboxPublication event =
            new OutboxPublication(UUID.randomUUID(), UUID.randomUUID(), "{\"stored\":true}");
    OutboxRelay relay =
            new OutboxRelay(
                    repository,
                    publisher,
                    new MessagingProperties("orders", 10, Duration.ofSeconds(7)),
                    new SimpleMeterRegistry());

    @BeforeEach
    void pending() {
        when(repository.findPending(Limit.of(10))).thenReturn(List.of(event));
        when(repository.markPublished(event.eventId())).thenReturn(1);
    }

    @Test
    void brokerFailureDoesNotMarkPublication() {
        doThrow(new PublicationException("broker unavailable"))
                .when(publisher)
                .publish(any(), anyString());
        assertThrows(PublicationException.class, () -> relay.publish(false));
        verify(repository, never()).markPublished(any());
    }

    @Test
    void crashAfterAckLeavesEventPending() {
        assertThrows(InjectedFailureException.class, () -> relay.publish(true));
        verify(publisher).publish(event.orderId(), event.payload());
        verify(repository, never()).markPublished(any());
    }

    @Test
    void marksOnlyAfterBrokerAck() {
        assertEquals(1, relay.publish(false));
        var order = inOrder(publisher, repository);
        order.verify(publisher).publish(event.orderId(), event.payload());
        order.verify(repository).markPublished(event.eventId());
    }

    @Test
    void missingMarkIsNotReportedAsPublished() {
        when(repository.markPublished(event.eventId())).thenReturn(0);
        assertThrows(PublicationException.class, () -> relay.publish(false));
    }

    @Test
    void laterFailureDoesNotUndoEarlierSuccessfulPublication() {
        var second = new OutboxPublication(UUID.randomUUID(), UUID.randomUUID(), "{}");
        when(repository.findPending(any())).thenReturn(List.of(event, second));
        doThrow(new PublicationException("broker unavailable"))
                .when(publisher)
                .publish(second.orderId(), second.payload());
        assertThrows(PublicationException.class, () -> relay.publish(false));
        verify(repository).markPublished(event.eventId());
        verify(repository, never()).markPublished(second.eventId());
    }
}
