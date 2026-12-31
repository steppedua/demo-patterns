package org.example.demopatterns.repository;

import java.util.UUID;
import org.example.demopatterns.entity.Delivery;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID> {}
