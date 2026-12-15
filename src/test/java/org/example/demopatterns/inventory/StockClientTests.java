package org.example.demopatterns.inventory;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.springboot.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import io.github.resilience4j.springboot.retry.autoconfigure.RetryAutoConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.example.demopatterns.demo.StockDemoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestClient;

/** Production YAML and real Spring aspects around HTTP, without PostgreSQL or Kafka. */
class StockClientTests {
    HttpServer server;
    ExecutorService executor;
    AtomicInteger failures = new AtomicInteger(), calls = new AtomicInteger();
    volatile int status = 503, delay;
    boolean unexpected;
    CircuitBreaker breaker;
    MeterRegistry meters;

    @Configuration(proxyBeanMethods = false)
    @EnableAspectJAutoProxy
    @Import({StockConfiguration.class, StockService.class, StockDemoService.class})
    static class TestConfiguration {}

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        server.createContext(
                "/internal/stock",
                exchange -> {
                    calls.incrementAndGet();
                    try {
                        if (delay > 0) Thread.sleep(delay);
                        int code =
                                failures.getAndUpdate(x -> Math.max(0, x - 1)) > 0 ? status : 200;
                        byte[] body = "AVAILABLE".getBytes();
                        exchange.sendResponseHeaders(code, body.length);
                        exchange.getResponseBody().write(body);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        exchange.close();
                    }
                });
        server.start();
    }

    void verify(Consumer<StockDemoService> scenario) {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(
                        AutoConfigurations.of(
                                CircuitBreakerAutoConfiguration.class,
                                RetryAutoConfiguration.class))
                .withUserConfiguration(TestConfiguration.class)
                .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                .withBean(
                        RestClient.Builder.class,
                        () ->
                                RestClient.builder()
                                        .requestInterceptor(
                                                (request, body, execution) -> {
                                                    if (unexpected)
                                                        throw new IllegalStateException(
                                                                "programming error");
                                                    return execution.execute(request, body);
                                                }))
                .withPropertyValues(
                        "demo.stock.base-url=http://127.0.0.1:" + server.getAddress().getPort())
                .run(
                        context -> {
                            assertNull(context.getStartupFailure());
                            assertTrue(AopUtils.isAopProxy(context.getBean(StockService.class)));
                            breaker =
                                    context.getBean(CircuitBreakerRegistry.class)
                                            .circuitBreaker("stock");
                            meters = context.getBean(MeterRegistry.class);
                            scenario.accept(context.getBean(StockDemoService.class));
                        });
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
        if (executor != null) executor.shutdownNow();
    }

    @Test
    void retriesThroughSpringProxyAndCountsPhysicalFailures() {
        failures.set(2);
        verify(
                client -> {
                    assertEquals("AVAILABLE", client.fetch().result());
                    assertEquals(3, calls.get());
                    assertEquals(2, breaker.getMetrics().getNumberOfFailedCalls());
                    assertEquals(1, breaker.getMetrics().getNumberOfSuccessfulCalls());
                    assertEquals(1, meters.counter("demo.stock.logical").count());
                    assertEquals(3, meters.counter("demo.stock.attempts").count());
                    assertEquals(2, meters.counter("demo.stock.retries").count());
                    assertEquals(0, meters.counter("demo.stock.failures").count());
                });
    }

    @Test
    void businessErrorsAreNeitherRetriedNorCountedByBreaker() {
        failures.set(20);
        status = 400;
        verify(
                client -> {
                    for (int i = 0; i < 5; i++) assertFalse(client.fetch().success());
                    assertEquals(5, calls.get());
                    assertEquals(CircuitBreaker.State.CLOSED, breaker.getState());
                    assertEquals(0, breaker.getMetrics().getNumberOfBufferedCalls());
                    assertEquals(0, meters.counter("demo.stock.retries").count());
                });
    }

    @Test
    void fourthPhysicalFailureOpensCircuitAndOpenIsNotRetried() {
        failures.set(20);
        verify(
                client -> {
                    assertFalse(client.fetch().success());
                    assertEquals(3, calls.get());
                    assertEquals("CLOSED", breaker.getState().name());
                    assertEquals("OPEN", client.fetch().state());
                    assertEquals(4, calls.get());
                    double retries = meters.counter("demo.stock.retries").count();
                    var rejected = client.fetch();
                    assertEquals("CallNotPermittedException", rejected.result());
                    assertEquals(4, calls.get());
                    assertEquals(retries, meters.counter("demo.stock.retries").count());
                    assertEquals(1, meters.get("demo.stock.circuit").gauge().value());
                    assertEquals(2, meters.counter("demo.stock.rejected").count());
                });
    }

    @Test
    void halfOpenNeedsTwoSuccessfulProbes() {
        verify(
                client -> {
                    breaker.transitionToOpenState();
                    breaker.transitionToHalfOpenState();
                    assertEquals("HALF_OPEN", client.fetch().state());
                    assertEquals("CLOSED", client.fetch().state());
                    assertEquals(2, calls.get());
                });
    }

    @Test
    void failedProbesReopenCircuit() {
        failures.set(20);
        verify(
                client -> {
                    breaker.transitionToOpenState();
                    breaker.transitionToHalfOpenState();
                    assertEquals("OPEN", client.fetch().state());
                    assertEquals(2, calls.get());
                    assertEquals("CallNotPermittedException", client.fetch().result());
                    assertEquals(2, calls.get());
                });
    }

    @Test
    void timeoutBoundsSlowHttpCalls() {
        delay = 1200;
        verify(
                client -> {
                    var result = client.fetch();
                    assertFalse(result.success());
                    assertEquals("ResourceAccessException", result.result());
                    assertEquals(3, calls.get());
                    assertTrue(result.elapsedMs() < 3500);
                    assertEquals(3, breaker.getMetrics().getNumberOfFailedCalls());
                });
    }

    @Test
    void connectionFailureIsRetriedWithinBudget() {
        verify(
                client -> {
                    server.stop(0);
                    var result = client.fetch();
                    assertEquals("ResourceAccessException", result.result());
                    assertEquals(3, meters.counter("demo.stock.attempts").count());
                    assertEquals(3, breaker.getMetrics().getNumberOfFailedCalls());
                });
    }

    @Test
    void programmingErrorsPropagateWithoutRetryOrFallback() {
        unexpected = true;
        verify(
                client -> {
                    assertThrows(IllegalStateException.class, client::fetch);
                    assertEquals(1, meters.counter("demo.stock.attempts").count());
                    assertEquals(0, meters.counter("demo.stock.retries").count());
                    assertEquals(0, meters.counter("demo.stock.failures").count());
                });
    }

    @Test
    void resetRestoresCallsThroughTheSameRegistryInstance() {
        verify(
                client -> {
                    breaker.transitionToOpenState();
                    assertFalse(client.fetch().success());
                    assertEquals(0, calls.get());
                    client.resetCircuit();
                    assertTrue(client.fetch().success());
                    assertEquals("CLOSED", breaker.getState().name());
                    assertEquals(1, calls.get());
                });
    }
}
