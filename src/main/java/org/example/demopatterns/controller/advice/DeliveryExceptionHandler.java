package org.example.demopatterns.controller.advice;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.util.concurrent.TimeoutException;
import org.example.demopatterns.controller.DeliveryController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

@RestControllerAdvice(assignableTypes = DeliveryController.class)
public class DeliveryExceptionHandler {

    @ExceptionHandler(CallNotPermittedException.class)
    public ProblemDetail circuitOpen() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "Circuit breaker open");
    }

    @ExceptionHandler({TimeoutException.class, ResourceAccessException.class})
    public ProblemDetail timeout() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.GATEWAY_TIMEOUT, "Delivery API timeout or connection failure");
    }

    @ExceptionHandler(HttpClientErrorException.class)
    public ProblemDetail unknownZone(HttpClientErrorException error) {
        return ProblemDetail.forStatusAndDetail(error.getStatusCode(), "Unknown delivery zone");
    }

    @ExceptionHandler(HttpServerErrorException.class)
    public ProblemDetail unavailable() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "Delivery API unavailable");
    }
}
