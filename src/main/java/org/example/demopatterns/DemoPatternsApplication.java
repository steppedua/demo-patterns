package org.example.demopatterns;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.resilience.annotation.EnableResilientMethods;

@SpringBootApplication
@EnableResilientMethods
public class DemoPatternsApplication {
    public static void main(String[] args) {
        SpringApplication.run(DemoPatternsApplication.class, args);
    }
}
