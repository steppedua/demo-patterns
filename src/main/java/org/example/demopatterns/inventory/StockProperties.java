package org.example.demopatterns.inventory;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("demo.stock")
public record StockProperties(String baseUrl, Duration connectTimeout, Duration readTimeout) {}
