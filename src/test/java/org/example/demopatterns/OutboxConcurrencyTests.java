package org.example.demopatterns;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.example.demopatterns.ordering.OrderService;
import org.example.demopatterns.outbox.KafkaOutboxPublisher;
import org.example.demopatterns.outbox.OutboxRelay;
import org.example.demopatterns.shared.InjectedFailureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ActiveProfiles("integration")
@ContextConfiguration(initializers = IntegrationDatabaseGuard.class)
@Tag("integration")
@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
class OutboxConcurrencyTests {
    @Autowired OutboxRelay relay;
    @Autowired OrderService orders;
    @Autowired JdbcTemplate db;
    @MockitoBean KafkaOutboxPublisher publisher;

    @BeforeEach
    void clean() {
        assertEquals("patterns_test", db.queryForObject("SELECT current_database()", String.class));
        db.execute(
                "TRUNCATE shipping.inbox, shipping.shipments, ordering.outbox, ordering.orders CASCADE");
        // Do not delete ShedLock rows: its provider caches their existence.
        db.update(
                "UPDATE ordering.shedlock SET lock_until = (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') - interval '1 second'");
    }

    @Test
    void secondSenderSkipsWhileDatabaseLockIsOwned() throws Exception {
        orders.create(false);
        orders.create(false);
        var sending = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(
                        invocation -> {
                            assertFalse(
                                    TransactionSynchronizationManager.isActualTransactionActive());
                            assertTrue(
                                    db.queryForObject(
                                            "SELECT lock_until > CURRENT_TIMESTAMP AT TIME ZONE 'UTC' FROM ordering.shedlock WHERE name = 'outboxRelay'",
                                            Boolean.class));
                            sending.countDown();
                            assertTrue(release.await(10, TimeUnit.SECONDS));
                            return null;
                        })
                .when(publisher)
                .publish(any(), anyString());
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var owner = executor.submit(() -> relay.publish(false));
            try {
                assertTrue(sending.await(5, TimeUnit.SECONDS));
                assertNull(executor.submit(() -> relay.publish(false)).get(3, TimeUnit.SECONDS));
            } finally {
                release.countDown();
            }
            assertEquals(2, owner.get(5, TimeUnit.SECONDS));
        }
        verify(publisher, times(2)).publish(any(), anyString());
    }

    @Test
    void expiredDatabaseLockCanBeAcquiredAfterWorkerDeath() {
        orders.create(false);
        db.update(
                """
                INSERT INTO ordering.shedlock(name, lock_until, locked_at, locked_by)
                VALUES ('outboxRelay', (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') + interval '1 minute',
                        CURRENT_TIMESTAMP AT TIME ZONE 'UTC', 'dead-worker')
                ON CONFLICT (name) DO UPDATE SET lock_until = EXCLUDED.lock_until, locked_by = EXCLUDED.locked_by
                """);
        assertNull(relay.publish(false));
        verifyNoInteractions(publisher);
        db.update(
                "UPDATE ordering.shedlock SET lock_until = (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') - interval '1 second' WHERE name = 'outboxRelay'");
        assertEquals(1, relay.publish(false));
        verify(publisher).publish(any(), anyString());
    }

    @Test
    void exceptionReleasesJobLockAndLeavesUnmarkedMessageForRetry() {
        orders.create(false);
        assertThrows(InjectedFailureException.class, () -> relay.publish(true));
        assertEquals(
                1,
                db.queryForObject(
                        "SELECT count(*) FROM ordering.outbox WHERE published_at IS NULL",
                        Integer.class));
        assertTrue(
                db.queryForObject(
                        "SELECT lock_until <= CURRENT_TIMESTAMP AT TIME ZONE 'UTC' FROM ordering.shedlock WHERE name = 'outboxRelay'",
                        Boolean.class));
        assertEquals(1, relay.publish(false));
        verify(publisher, times(2)).publish(any(), anyString());
    }
}
