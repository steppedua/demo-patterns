package org.example.demopatterns.shipping;

import org.example.demopatterns.messaging.OrderCreatedEvent;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class OrderCreatedListener {
    private final ShipmentService shipments;
    private final ObjectMapper mapper;

    public OrderCreatedListener(ShipmentService shipments, ObjectMapper mapper) {
        this.shipments = shipments;
        this.mapper = mapper;
    }

    @KafkaListener(topics = "${demo.messaging.topic}")
    public void receive(String payload) {
        shipments.handle(mapper.readValue(payload, OrderCreatedEvent.class));
        // Transactional proxy has committed before the listener returns (RECORD ack).
    }
}
