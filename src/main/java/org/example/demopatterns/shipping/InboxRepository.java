package org.example.demopatterns.shipping;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InboxRepository extends JpaRepository<InboxReceipt, UUID> {
    // A single SQL statement arbitrates concurrent deliveries. exists + save is a race.
    // Run inside ShipmentService's transaction so the receipt rolls back with the effect.
    @Modifying
    @Query(
            value = "INSERT INTO shipping.inbox(event_id) VALUES (:id) ON CONFLICT DO NOTHING",
            nativeQuery = true)
    int claim(@Param("id") UUID eventId);
}
