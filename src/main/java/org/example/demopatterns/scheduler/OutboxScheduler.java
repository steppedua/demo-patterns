package org.example.demopatterns.scheduler;

import lombok.RequiredArgsConstructor;
import org.example.demopatterns.config.OutboxProperties;
import org.example.demopatterns.service.OrderOutboxSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OutboxScheduler {
    private final OutboxProperties properties;
    private final OrderOutboxSender sender;

    @Scheduled(fixedDelayString = "${app.outbox.delay}")
    public void processOrderOutbox() {
        switch (properties.strategy()) {
            case SKIP_LOCKED -> sender.withSkipLocked();
            case SHEDLOCK -> sender.withShedLock();
        }
    }
}
