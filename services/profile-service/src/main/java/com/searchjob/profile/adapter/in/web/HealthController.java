package com.searchjob.profile.adapter.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Inbound health and readiness probes. */
@RestController
@Tag(name = "Health & Diagnostics", description = "Kiểm tra tình trạng hoạt động và tính sẵn sàng của profile-service")
public class HealthController {

    @Operation(summary = "Liveness probe", description = "Kiểm tra xem profile-service có đang sống (UP) hay không")
    @ApiResponse(responseCode = "200", description = "Service đang hoạt động bình thường")
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    @Operation(summary = "Readiness probe", description = "Kiểm tra xem profile-service đã sẵn sàng tiếp nhận traffic hay chưa")
    @ApiResponse(responseCode = "200", description = "Service đã sẵn sàng tiếp nhận traffic")
    @GetMapping("/ready")
    public Map<String, String> ready() {
        return Map.of("status", "UP");
    }
}
