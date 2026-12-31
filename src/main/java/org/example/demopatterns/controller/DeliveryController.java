package org.example.demopatterns.controller;

import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import org.example.demopatterns.client.DeliveryClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class DeliveryController {
    private final DeliveryClient client;

    @GetMapping("/api/delivery/quotes/{zone}")
    public CompletableFuture<DeliveryClient.Quote> quote(@PathVariable String zone) {
        return client.quote(zone);
    }
}
