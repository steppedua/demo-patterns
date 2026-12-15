package org.example.demopatterns;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.example.demopatterns.outbox.KafkaOutboxPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

/** Exercises the real HTTP entry point, Spring beans and PostgreSQL transaction boundaries. */
@ActiveProfiles("integration")
@ContextConfiguration(initializers = IntegrationDatabaseGuard.class)
@Tag("integration")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.kafka.listener.auto-startup=false")
class OutboxHttpTransactionTests {
    @Autowired JdbcTemplate db;
    @Autowired DataSource dataSource;
    @Autowired Environment environment;
    @MockitoBean KafkaOutboxPublisher publisher;

    @BeforeEach
    void clean() {
        assertEquals("patterns_test", db.queryForObject("SELECT current_database()", String.class));
        db.execute(
                "TRUNCATE shipping.inbox, shipping.shipments, ordering.outbox, ordering.orders CASCADE");
    }

    @Test
    void httpRelayHoldsSchedulerLockWithoutDatabaseTransactionDuringSend() {
        var http =
                RestClient.create(
                        "http://localhost:" + environment.getRequiredProperty("local.server.port"));
        http.post().uri("/api/demo/orders").retrieve().toBodilessEntity();
        doAnswer(
                        invocation -> {
                            assertFalse(
                                    TransactionSynchronizationManager.isActualTransactionActive());
                            assertTrue(
                                    db.queryForObject(
                                            "SELECT lock_until > CURRENT_TIMESTAMP AT TIME ZONE 'UTC' FROM ordering.shedlock WHERE name = 'outboxRelay'",
                                            Boolean.class));
                            // The job lock is owned; no transaction holds the outbox row during
                            // I/O.
                            try (var connection = dataSource.getConnection()) {
                                connection.setAutoCommit(false);
                                try (var query =
                                        connection.prepareStatement(
                                                """
                        SELECT published_at FROM ordering.outbox
                        WHERE order_id = ? FOR UPDATE NOWAIT
                        """)) {
                                    query.setObject(1, invocation.getArgument(0, UUID.class));
                                    try (var result = query.executeQuery()) {
                                        assertTrue(result.next());
                                        assertNull(result.getObject("published_at"));
                                    }
                                } finally {
                                    connection.rollback();
                                }
                            }
                            return null;
                        })
                .when(publisher)
                .publish(any(), anyString());

        var response = http.post().uri("/api/demo/relay").retrieve().body(Map.class);

        assertEquals(1, response.get("published"));
        verify(publisher).publish(any(), anyString());
        assertEquals(
                1,
                db.queryForObject(
                        "SELECT count(*) FROM ordering.outbox WHERE published_at IS NOT NULL",
                        Integer.class));
    }
}
