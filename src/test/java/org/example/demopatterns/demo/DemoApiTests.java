package org.example.demopatterns.demo;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.ServletException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.example.demopatterns.inventory.stub.StockStubController;
import org.example.demopatterns.ordering.OrderService;
import org.example.demopatterns.outbox.OutboxEntry;
import org.example.demopatterns.outbox.OutboxRelay;
import org.example.demopatterns.shared.ApiExceptionHandler;
import org.example.demopatterns.shared.InjectedFailureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** HTTP routing and JSON contract through Spring MVC, without opening a server socket. */
class DemoApiTests {
    private final DemoSnapshotService snapshots = mock(DemoSnapshotService.class);
    private final OutboxRelay relay = mock(OutboxRelay.class);
    private final OrderService orders = mock(OrderService.class);
    private final StockDemoService stock = mock(StockDemoService.class);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc =
                MockMvcBuilders.standaloneSetup(
                                new DemoController(snapshots, relay, orders, stock),
                                new StockStubController())
                        .setControllerAdvice(new ApiExceptionHandler())
                        .build();
    }

    @Test
    void snapshotKeepsTheLiveDemoJsonContract() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        var event = new OutboxEntry(eventId, orderId, Instant.parse("2026-11-16T10:00:00Z"), null);
        when(snapshots.read()).thenReturn(new DemoSnapshot(3, 1, 2.5, 2, 2, List.of(event), 4));

        mvc.perform(get("/api/demo/outbox"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders").value(3))
                .andExpect(jsonPath("$.pending").value(1))
                .andExpect(jsonPath("$.oldestSeconds").value(2.5))
                .andExpect(jsonPath("$.inboxReceipts").value(2))
                .andExpect(jsonPath("$.shipments").value(2))
                .andExpect(jsonPath("$.duplicateAttempts").value(4))
                .andExpect(jsonPath("$.events[0].orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.events[0].eventId").value(eventId.toString()));
    }

    @Test
    void orderAndRelayKeepTheirStatusCodes() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orders.create(false)).thenReturn(orderId);
        when(relay.publish(false)).thenReturn(1);

        mvc.perform(post("/api/demo/orders"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()));
        mvc.perform(post("/api/demo/relay"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(1));
    }

    @Test
    void busyRelayReturnsZeroInsteadOfNull() throws Exception {
        when(relay.publish(false)).thenReturn(null);
        mvc.perform(post("/api/demo/relay"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(0));
    }

    @Test
    void stockAndResetKeepTheirRoutesAndStatusCodes() throws Exception {
        when(stock.fetch())
                .thenReturn(
                        new StockResult(true, "AVAILABLE", "CLOSED", 100),
                        new StockResult(false, "CallNotPermittedException", "OPEN", 0));
        mvc.perform(post("/api/demo/stock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("AVAILABLE"));
        mvc.perform(post("/api/demo/stock"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.state").value("OPEN"));
        mvc.perform(post("/api/demo/stock/reset"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CLOSED"));
        verify(stock).resetCircuit();
    }

    @Test
    void injectedCrashIsReportedAsServiceUnavailable() throws Exception {
        when(relay.publish(true))
                .thenThrow(
                        new InjectedFailureException(
                                "Injected crash after Kafka ACK before DB mark"));

        mvc.perform(post("/api/demo/relay").param("crashAfterAck", "true"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(
                        jsonPath("$.detail")
                                .value("Injected crash after Kafka ACK before DB mark"));
    }

    @Test
    void invalidScenarioIsAClientError() throws Exception {
        mvc.perform(post("/api/demo/stock/scenario").param("failures", "-1"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/demo/stock/scenario").param("status", "201"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/demo/stock/scenario").param("delayMs", "3001"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void programmingErrorsAreNotDisguisedAsBadRequests() {
        var failure = new IllegalArgumentException("Invalid internal state");
        when(relay.publish(false)).thenThrow(failure);

        var exception =
                assertThrows(ServletException.class, () -> mvc.perform(post("/api/demo/relay")));
        assertSame(failure, exception.getCause());
    }
}
