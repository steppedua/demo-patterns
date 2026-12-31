package org.example.demopatterns.repository;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.example.demopatterns.entity.OutboxEvent;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.QueryHints;

public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {

    // Для Hibernate -2 означает SKIP LOCKED.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    List<OutboxEvent> findLockedByPublishedAtIsNullOrderByCreatedAtAscEventIdAsc(Limit limit);

    List<OutboxEvent> findByPublishedAtIsNullOrderByCreatedAtAscEventIdAsc(Limit limit);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<OutboxEvent> findByPublishedAtBeforeOrderByPublishedAt(Instant cutoff, Limit limit);

    boolean existsByEventIdAndPublishedAtIsNull(UUID eventId);

    long countByPublishedAtIsNull();

    Optional<OutboxEvent> findFirstByPublishedAtIsNullOrderByCreatedAtAsc();
}
