package org.example.demopatterns.outbox;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface OutboxRepository extends Repository<OutboxMessage, UUID> {
    @Transactional(readOnly = true, timeout = 5)
    @Query(
            """
            SELECT new org.example.demopatterns.outbox.OutboxPublication(m.eventId, m.orderId, m.payload)
            FROM OutboxMessage m WHERE m.publishedAt IS NULL ORDER BY m.createdAt, m.eventId
            """)
    List<OutboxPublication> findPending(Limit limit);

    @Transactional(timeout = 5)
    @Modifying
    @Query(
            value =
                    "UPDATE ordering.outbox SET published_at = clock_timestamp() WHERE event_id = :id AND published_at IS NULL",
            nativeQuery = true)
    int markPublished(@Param("id") UUID eventId);

    @Query(
            """
            SELECT new org.example.demopatterns.outbox.OutboxEntry(
                m.eventId, m.orderId, m.createdAt, m.publishedAt)
            FROM OutboxMessage m
            ORDER BY m.createdAt DESC, m.eventId DESC
            """)
    List<OutboxEntry> findRecent(Limit limit);

    @Query("SELECT count(m) FROM OutboxMessage m WHERE m.publishedAt IS NULL")
    long countPending();

    @Query(
            value =
                    "SELECT coalesce(extract(epoch FROM (now() - min(created_at))), 0) FROM"
                            + " ordering.outbox WHERE published_at IS NULL",
            nativeQuery = true)
    double oldestPendingSeconds();
}
