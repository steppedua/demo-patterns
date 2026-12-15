package org.example.demopatterns.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "demo.messaging.polling-enabled", havingValue = "true")
public class OutboxWorker {
    private final OutboxRelay relay;

    public OutboxWorker(OutboxRelay relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${demo.messaging.poll-delay:5s}")
    public void poll() {
        relay.publish(false);
    }
}
