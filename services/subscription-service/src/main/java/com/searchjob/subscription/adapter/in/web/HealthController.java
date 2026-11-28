package com.searchjob.subscription.adapter.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Inbound web adapter for liveness and readiness health probes.
 */
@RestController
@Tag(name = "Health & Readiness", description = "Endpoints kiểm tra trạng thái hoạt động của subscription-service")
public class HealthController {

    @GetMapping("/health")
    @Operation(summary = "Liveness probe kiểm tra service đang chạy")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "UP", "service", "subscription-service"));
    }

    @GetMapping("/ready")
    @Operation(summary = "Readiness probe kiểm tra service sẵn sàng tiếp nhận traffic")
    public ResponseEntity<Map<String, String>> ready() {
        return ResponseEntity.ok(Map.of("status", "READY", "service", "subscription-service"));
    }
}
