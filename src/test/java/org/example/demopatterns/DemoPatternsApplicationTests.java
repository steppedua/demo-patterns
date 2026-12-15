package org.example.demopatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.example.demopatterns.demo.DemoSnapshotService;
import org.example.demopatterns.messaging.OrderCreatedEvent;
import org.example.demopatterns.ordering.OrderService;
import org.example.demopatterns.outbox.OutboxRelay;
import org.example.demopatterns.outbox.OutboxRepository;
import org.example.demopatterns.shared.InjectedFailureException;
import org.example.demopatterns.shipping.ShipmentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@org.springframework.test.annotation.DirtiesContext(
        classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@ActiveProfiles("integration")
@ContextConfiguration(initializers = IntegrationDatabaseGuard.class)
@Tag("integration")
@SpringBootTest(
        properties = {
            "demo.messaging.topic=orders.integration",
            "spring.kafka.consumer.group-id=shipping-integration"
        })
class DemoPatternsApplicationTests {
    @DynamicPropertySource
    static void isolatedKafka(DynamicPropertyRegistry properties) {
        String suffix = UUID.randomUUID().toString();
        properties.add("demo.messaging.topic", () -> "orders.test." + suffix);
        properties.add("spring.kafka.consumer.group-id", () -> "shipping-test-" + suffix);
    }

    @Autowired MeterRegistry metrics;
    @Autowired OrderService orders;
    @Autowired OutboxRelay relay;
    @Autowired DemoSnapshotService inspection;
    @Autowired ShipmentService consumer;
    @Autowired OutboxRepository outbox;
    @Autowired JdbcTemplate db;

    long count(String table) {
        return db.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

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
    void rollsBackBothOrderAndEvent() {
        assertThrows(InjectedFailureException.class, () -> orders.create(true));
        assertEquals(0, count("ordering.orders"));
        assertEquals(0, count("ordering.outbox"));
    }

    @Test
    void kafkaRedeliveryDoesNotDuplicateShipment() throws Exception {
        double before = metrics.counter("demo.consumer.deliveries").count();
        double beforeDuplicates = metrics.counter("demo.consumer.duplicates").count();
        UUID order = orders.create(false);
        assertThrows(InjectedFailureException.class, () -> relay.publish(true));
        assertEquals(1, outbox.countPending());
        assertEquals(1, relay.publish(false));
        long until = System.nanoTime() + 15_000_000_000L;
        while ((count("shipping.shipments") != 1
                        || metrics.counter("demo.consumer.deliveries").count() < before + 2
                        || metrics.counter("demo.consumer.duplicates").count()
                                < beforeDuplicates + 1)
                && System.nanoTime() < until) Thread.sleep(100);
        assertTrue(metrics.counter("demo.consumer.deliveries").count() >= before + 2);
        assertTrue(metrics.counter("demo.consumer.duplicates").count() >= beforeDuplicates + 1);
        assertEquals(1, count("shipping.shipments"));
        assertEquals(0, outbox.countPending());
        // Explicit duplicate proves consumer guarantee independently of Kafka timing.
        String event =
                db.queryForObject(
                        "SELECT event_id::text FROM ordering.outbox WHERE order_id=?",
                        String.class,
                        order);
        consumer.handle(new OrderCreatedEvent(UUID.fromString(event), order, 1));
        assertEquals(1, count("shipping.inbox"));
        assertEquals(1, count("shipping.shipments"));
        var snapshot = inspection.read();
        assertEquals(1, snapshot.inboxReceipts());
        assertEquals(1, snapshot.shipments());
        assertTrue(snapshot.duplicateAttempts() >= beforeDuplicates + 1);
    }

    @Test
    void businessFailureRollsBackInbox() {
        UUID order = UUID.randomUUID(), event = UUID.randomUUID();
        db.update("INSERT INTO shipping.shipments(order_id) VALUES (?)", order);
        assertThrows(
                RuntimeException.class,
                () -> consumer.handle(new OrderCreatedEvent(event, order, 1)));
        assertEquals(0, count("shipping.inbox"));
    }
}
