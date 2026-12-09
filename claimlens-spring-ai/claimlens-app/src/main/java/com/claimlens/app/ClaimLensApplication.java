package com.claimlens.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * ClaimLens — Spring AI Edition.
 *
 * <p>Run: {@code mvn -pl claimlens-app spring-boot:run} (default profile is
 * the fully offline "stub" LLM), then open http://localhost:8080 for the
 * demo page or http://localhost:8080/swagger-ui.html for the API.
 */
@SpringBootApplication(scanBasePackages = "com.claimlens")
public class ClaimLensApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClaimLensApplication.class, args);
    }
}
