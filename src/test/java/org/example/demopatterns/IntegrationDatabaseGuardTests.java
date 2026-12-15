package org.example.demopatterns;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;

class IntegrationDatabaseGuardTests {
    private final IntegrationDatabaseGuard guard = new IntegrationDatabaseGuard();

    @Test
    void acceptsOnlyTheTestDatabase() {
        try (var context = context("jdbc:postgresql://postgres:5432/patterns_test")) {
            assertDoesNotThrow(() -> guard.initialize(context));
        }
    }

    @Test
    void rejectsTheDemoDatabaseBeforeContextRefresh() {
        try (var context = context("jdbc:postgresql://postgres:5432/patterns")) {
            assertThrows(IllegalStateException.class, () -> guard.initialize(context));
        }
    }

    private GenericApplicationContext context(String url) {
        var context = new GenericApplicationContext();
        context.getEnvironment()
                .getPropertySources()
                .addFirst(new MapPropertySource("test", Map.of("spring.datasource.url", url)));
        return context;
    }
}
