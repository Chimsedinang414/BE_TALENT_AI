package com.searchjob.auth.adapter.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Inbound REST adapter exposing lightweight container health and readiness probes without hitting the database. */
@RestController
@Tag(name = "Health & Readiness", description = "Endpoints kiểm tra trạng thái hoạt động của auth-service")
public class HealthController {

    @GetMapping("/health")
    @Operation(summary = "Liveness probe kiểm tra service đang chạy")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "UP", "service", "auth-service"));
    }

    @GetMapping("/ready")
    @Operation(summary = "Readiness probe kiểm tra service sẵn sàng tiếp nhận traffic")
    public ResponseEntity<Map<String, String>> ready() {
        return ResponseEntity.ok(Map.of("status", "READY", "service", "auth-service"));
    }
}
