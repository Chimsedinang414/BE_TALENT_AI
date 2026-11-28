package com.searchjob.notification.adapter.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@Tag(name = "Health Check", description = "Kiểm tra tình trạng hoạt động của service")
public class HealthController {

    @Operation(summary = "Kiểm tra liveness của service")
    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "ok", "service", "notification-service", "timestamp", Instant.now().toString());
    }

    @Operation(summary = "Kiểm tra readiness của service")
    @GetMapping("/ready")
    public Map<String, Object> ready() {
        return Map.of("status", "ready", "service", "notification-service", "timestamp", Instant.now().toString());
    }
}
