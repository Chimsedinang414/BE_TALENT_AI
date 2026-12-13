package com.searchjob.chat.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * Lightweight health probe endpoint matching Docker healthcheck conventions across TalentAI services.
 */
@RestController
public class HealthController {

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "service", "chat-service",
                "timestamp", Instant.now().toString());
    }
}
