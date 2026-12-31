package org.example.demopatterns.config;

import java.util.Optional;
import java.util.UUID;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.apache.kafka.clients.admin.NewTopic;
import org.example.demopatterns.repository.TaskLockRepository;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableKafka
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "${app.outbox.lease}")
@EnableConfigurationProperties(OutboxProperties.class)
public class MessagingConfig {
    @Bean
    LockProvider lockProvider(TaskLockRepository locks) {
        return config -> {
            UUID owner = UUID.randomUUID();
            if (!locks.acquire(config.getName(), owner, config.getLockAtMostUntil())) {
                return Optional.empty();
            }
            return Optional.of(
                    () -> locks.release(config.getName(), owner, config.getUnlockTime()));
        };
    }

    @Bean
    NewTopic ordersTopic(OutboxProperties properties) {
        return TopicBuilder.name(properties.topic()).partitions(2).replicas(1).build();
    }
}
