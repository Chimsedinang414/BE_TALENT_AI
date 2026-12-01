package com.searchjob.jobpostingservice.presentation.rest.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(
    name = "Health & Readiness",
    description = "Endpoints kiểm tra trạng thái hoạt động của service")
public class HealthController {
  private final JdbcTemplate jdbc;
  private final com.searchjob.jobpostingservice.infrastructure.search.ProjectionClient search;
  private final String readStore;

  public HealthController(
      JdbcTemplate jdbc,
      com.searchjob.jobpostingservice.infrastructure.search.ProjectionClient search,
      @org.springframework.beans.factory.annotation.Value("${jobs.cqrs.read-store:elasticsearch}")
          String readStore) {
    this.jdbc = jdbc;
    this.search = search;
    this.readStore = readStore;
  }

  @GetMapping("/health")
  @Operation(summary = "Liveness probe", description = "Kiểm tra service còn chạy hay không")
  @ApiResponses({
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
        responseCode = "200",
        description = "Service đang hoạt động bình thường")
  })
  public Map<String, String> health() {
    return Map.of("status", "UP", "service", "job-posting-service");
  }

  @GetMapping("/ready")
  @Operation(
      summary = "Readiness probe",
      description = "Kiểm tra kết nối cơ sở dữ liệu để tiếp nhận traffic")
  @ApiResponses({
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
        responseCode = "200",
        description = "Database kết nối thành công, sẵn sàng nhận request"),
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
        responseCode = "503",
        description = "Database không khả dụng, service chưa sẵn sàng")
  })
  public ResponseEntity<Map<String, String>> ready() {
    try {
      jdbc.queryForObject("SELECT 1", Integer.class);
      if (readStore.equals("elasticsearch")) search.checkReady();
      return ResponseEntity.ok(Map.of("status", "UP"));
    } catch (RuntimeException exception) {
      return ResponseEntity.status(503).body(Map.of("status", "DOWN"));
    }
  }
}
