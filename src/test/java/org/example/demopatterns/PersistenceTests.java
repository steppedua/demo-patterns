package org.example.demopatterns;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.example.demopatterns.messaging.OrderCreatedEvent;
import org.example.demopatterns.ordering.OrderService;
import org.example.demopatterns.outbox.OutboxRepository;
import org.example.demopatterns.shipping.ShipmentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import tools.jackson.databind.ObjectMapper;

/** Real PostgreSQL is essential: the inbox relies on ON CONFLICT and transaction isolation. */
@org.springframework.test.context.ActiveProfiles("integration")
@ContextConfiguration(initializers = IntegrationDatabaseGuard.class)
@Tag("integration")
@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
class PersistenceTests {
    @Autowired OrderService orders;
    @Autowired ShipmentService shipments;
    @Autowired OutboxRepository outbox;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper mapper;

    @BeforeEach
    void clean() {
        assertEquals(
                "patterns_test",
                db.queryForObject("SELECT current_database()", String.class),
                "Integration tests may truncate only patterns_test");
        db.execute(
                "TRUNCATE shipping.inbox, shipping.shipments, ordering.outbox, ordering.orders"
                        + " CASCADE");
    }

    @Test
    void commitsOrderAndEventTogether() {
        var order = orders.create(false);
        assertEquals(
                1L,
                db.queryForObject(
                        "SELECT count(*) FROM ordering.orders WHERE id=?", Long.class, order));
        var publication = outbox.findPending(Limit.of(1)).getFirst();
        assertEquals(order, publication.orderId());
        assertEquals(
                new OrderCreatedEvent(publication.eventId(), order, 1),
                mapper.readValue(publication.payload(), OrderCreatedEvent.class));
        assertEquals(
                publication.payload(),
                db.queryForObject(
                        "SELECT payload FROM ordering.outbox WHERE event_id=?",
                        String.class,
                        publication.eventId()));
        assertEquals(1, outbox.countPending());
        assertTrue(outbox.oldestPendingSeconds() >= 0);
    }

    @Test
    void publicationQueriesKeepHistoryAfterRemovingAnEventFromPending() {
        var orderId = orders.create(false);
        var pending = outbox.findPending(Limit.of(1)).getFirst();
        var before = outbox.findRecent(Limit.of(1)).getFirst();
        assertEquals(orderId, before.orderId());
        assertEquals(pending.eventId(), before.eventId());
        assertNull(before.publishedAt());

        assertEquals(1, outbox.markPublished(pending.eventId()));

        assertTrue(outbox.findPending(Limit.of(1)).isEmpty());
        assertEquals(0, outbox.countPending());
        var after = outbox.findRecent(Limit.of(1)).getFirst();
        assertEquals(before.eventId(), after.eventId());
        assertNotNull(after.publishedAt());
    }

    @Test
    void concurrentDeliveriesProduceOneEffect() throws Exception {
        var event = new OrderCreatedEvent(UUID.randomUUID(), UUID.randomUUID(), 1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<Void> deliver =
                    () -> {
                        shipments.handle(event);
                        return null;
                    };
            var first = executor.submit(deliver);
            var second = executor.submit(deliver);
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }
        assertEquals(1L, db.queryForObject("SELECT count(*) FROM shipping.shipments", Long.class));
        assertEquals(1L, db.queryForObject("SELECT count(*) FROM shipping.inbox", Long.class));
    }

    @Test
    void differentEventForSameOrderFailsAndCanBeRetriedAfterRepair() {
        UUID order = UUID.randomUUID();
        shipments.handle(new OrderCreatedEvent(UUID.randomUUID(), order, 1));
        var conflicting = new OrderCreatedEvent(UUID.randomUUID(), order, 1);
        assertThrows(RuntimeException.class, () -> shipments.handle(conflicting));
        assertEquals(
                0L,
                db.queryForObject(
                        "SELECT count(*) FROM shipping.inbox WHERE event_id=?",
                        Long.class,
                        conflicting.eventId()));
        db.update("DELETE FROM shipping.shipments WHERE order_id=?", order);
        shipments.handle(conflicting);
        assertEquals(1L, db.queryForObject("SELECT count(*) FROM shipping.shipments", Long.class));
    }
}
