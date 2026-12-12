package com.searchjob.application.infrastructure.web;

import com.searchjob.application.infrastructure.storage.ResumeStorage;
import com.searchjob.application.infrastructure.search.ElasticsearchProjectionClient;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;

@RestController
@Tag(name="Kiểm tra dịch vụ")
@SecurityRequirements
public class HealthController {
    private final JdbcTemplate jdbc;
    private final ResumeStorage storage;
    private final ElasticsearchProjectionClient search;
    private final com.searchjob.application.infrastructure.search.InterviewSearch interviews;
    public HealthController(JdbcTemplate jdbc, ResumeStorage storage, ElasticsearchProjectionClient search,
            com.searchjob.application.infrastructure.search.InterviewSearch interviews) { this.jdbc=jdbc; this.storage=storage; this.search=search; this.interviews=interviews; }
    @Operation(summary="Kiểm tra tiến trình hoạt động", description="Không cần token. Trả UP khi ứng dụng đang phục vụ; không kiểm tra database hoặc lưu trữ CV.")
    @ApiResponse(responseCode="200", description="Ứng dụng đang hoạt động")
    @GetMapping("/health") public Map<String,String> health() { return Map.of("status", "UP"); }
    @Operation(summary="Kiểm tra sẵn sàng phục vụ", description="Không cần token. Kiểm tra database và khả năng sẵn sàng của lưu trữ CV.")
    @ApiResponse(responseCode="200", description="Dịch vụ sẵn sàng")
    @ApiResponse(responseCode="503", description="Database hoặc lưu trữ chưa sẵn sàng")
    @GetMapping("/ready") public ResponseEntity<Map<String,String>> ready() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class); storage.checkReady(); search.checkReady(); interviews.checkReady();
            return ResponseEntity.ok(Map.of("status", "UP"));
        } catch (RuntimeException e) { return ResponseEntity.status(503).body(Map.of("status", "DOWN")); }
    }
}
