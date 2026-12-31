package org.example.demopatterns.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.UUID;
import org.example.demopatterns.entity.TaskLock;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;

public interface TaskLockRepository extends Repository<TaskLock, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    TaskLock findByName(String name);

    @Transactional
    default boolean acquire(String name, UUID owner, Instant until) {
        var lock = findByName(name);
        if (lock.getLockUntil().isAfter(Instant.now())) {
            return false;
        }
        lock.setOwner(owner);
        lock.setLockUntil(until);
        return true;
    }

    @Transactional
    default void release(String name, UUID owner, Instant until) {
        var lock = findByName(name);
        if (owner.equals(lock.getOwner())) {
            lock.setOwner(null);
            lock.setLockUntil(until);
        }
    }
}
