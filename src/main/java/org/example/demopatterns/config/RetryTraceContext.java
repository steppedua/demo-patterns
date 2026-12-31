package org.example.demopatterns.config;

import io.github.resilience4j.core.ContextPropagator;
import io.micrometer.context.ContextSnapshot;
import io.micrometer.context.ContextSnapshotFactory;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

// Resilience4j планирует повтор в собственном пуле, вне Spring TaskExecutor.
public class RetryTraceContext implements ContextPropagator<ContextSnapshot> {
    private final ContextSnapshotFactory snapshots = ContextSnapshotFactory.builder().build();
    private final ThreadLocal<ContextSnapshot.Scope> scope = new ThreadLocal<>();

    @Override
    public Supplier<Optional<ContextSnapshot>> retrieve() {
        return () -> Optional.of(snapshots.captureAll());
    }

    @Override
    public Consumer<Optional<ContextSnapshot>> copy() {
        return context -> context.ifPresent(snapshot -> scope.set(snapshot.setThreadLocals()));
    }

    @Override
    public Consumer<Optional<ContextSnapshot>> clear() {
        return context -> {
            var previous = scope.get();
            scope.remove();
            if (previous != null) {
                previous.close();
            }
        };
    }
}
