package org.example.demopatterns;

import java.util.regex.Pattern;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

/** Reject unsafe integration targets before Spring initializes schema.sql. */
public class IntegrationDatabaseGuard
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    private static final Pattern TEST_URL =
            Pattern.compile("^jdbc:postgresql://[^/?]+/patterns_test(?:\\?.*)?$");

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        String url = context.getEnvironment().getProperty("spring.datasource.url");
        if (url == null || !TEST_URL.matcher(url).matches()) {
            throw new IllegalStateException(
                    "Integration tests require patterns_test before schema initialization");
        }
    }
}
