package org.example.demopatterns.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.example.demopatterns.service.OrderService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orders;

    public record CreateOrder(@NotBlank @Size(max = 100) String sku, @Positive int quantity) {}

    public record Created(UUID orderId) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Created create(
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 128) String key,
            @Valid @RequestBody CreateOrder request) {
        return new Created(orders.create(key, request.sku(), request.quantity()));
    }

    @GetMapping("/{id}")
    public OrderService.Status status(@PathVariable UUID id) {
        return orders.status(id);
    }
}
