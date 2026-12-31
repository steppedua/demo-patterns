package org.example.demopatterns.repository;

import java.util.Optional;
import java.util.UUID;
import org.example.demopatterns.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, UUID> {
    Optional<Order> findByIdempotencyKey(String key);
}
