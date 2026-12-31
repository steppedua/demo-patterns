package org.example.demopatterns.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "shedlock")
public class TaskLock {
    @Id
    @Column(length = 64)
    private String name;

    @Column(nullable = false)
    private Instant lockUntil;

    private UUID owner;
}
