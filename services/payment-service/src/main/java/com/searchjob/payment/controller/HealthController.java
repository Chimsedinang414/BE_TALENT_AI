package com.searchjob.payment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@Tag(name = "Health & Readiness", description = "Endpoints kiểm tra trạng thái hoạt động của service (Kubernetes / Docker health probes)")
public class HealthController {

    @GetMapping("/health")
    @Operation(summary = "Liveness probe kiểm tra service đang chạy")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "UP", "service", "payment-service"));
    }

    @GetMapping("/ready")
    @Operation(summary = "Readiness probe kiểm tra service sẵn sàng tiếp nhận traffic")
    public ResponseEntity<Map<String, String>> ready() {
        return ResponseEntity.ok(Map.of("status", "READY", "service", "payment-service"));
    }
}

