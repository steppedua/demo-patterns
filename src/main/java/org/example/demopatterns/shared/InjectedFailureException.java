package org.example.demopatterns.shared;

/** Intentional fault injection, only used by this local teaching application. */
public class InjectedFailureException extends RuntimeException {
    public InjectedFailureException(String message) {
        super(message);
    }
}
