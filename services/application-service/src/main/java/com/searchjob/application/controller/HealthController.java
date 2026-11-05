package com.searchjob.application.controller;

import com.searchjob.application.service.ResumeStorage;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
public class HealthController {
    private final JdbcTemplate jdbc;
    private final ResumeStorage storage;
    public HealthController(JdbcTemplate jdbc, ResumeStorage storage) { this.jdbc=jdbc; this.storage=storage; }
    @GetMapping("/health") public Map<String,String> health() { return Map.of("status", "UP"); }
    @GetMapping("/ready") public ResponseEntity<Map<String,String>> ready() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class); storage.checkReady();
            return ResponseEntity.ok(Map.of("status", "UP"));
        } catch (RuntimeException e) { return ResponseEntity.status(503).body(Map.of("status", "DOWN")); }
    }
}
