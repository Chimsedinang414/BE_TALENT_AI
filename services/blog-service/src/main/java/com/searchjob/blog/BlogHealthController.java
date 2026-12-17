package com.searchjob.blog;

import io.swagger.v3.oas.annotations.Hidden;
import java.time.Instant;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lightweight liveness probe matching Docker healthcheck conventions across TalentAI services
 * without querying MongoDB on every container health check.
 */
@Hidden
@RestController
class BlogHealthController {

    @GetMapping("/health")
    Map<String, String> health() {
        return Map.of(
                "status", "UP",
                "service", "blog-service",
                "timestamp", Instant.now().toString());
    }
}
