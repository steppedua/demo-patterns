package org.example.demopatterns.repository;

import java.util.UUID;
import org.example.demopatterns.entity.InboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InboxRepository extends JpaRepository<InboxEvent, Long> {
    boolean existsByConsumerAndEventId(String consumer, UUID eventId);
}
