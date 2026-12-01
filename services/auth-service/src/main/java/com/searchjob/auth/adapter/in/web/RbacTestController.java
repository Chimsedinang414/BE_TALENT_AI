package com.searchjob.auth.adapter.in.web;

import com.searchjob.auth.security.userdetails.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * RBAC verification endpoints restricted to non-production profiles (dev, test, local).
 */
@RestController
@RequestMapping("/api/v1/auth")
@Profile({"dev", "test", "local"})
@Tag(name = "RBAC", description = "Endpoint kiểm thử phân quyền (chỉ bật ở dev/test/local)")
@SecurityRequirement(name = "Bearer Authentication")
public class RbacTestController {

    @Operation(summary = "Candidate Dashboard (test phân quyền)")
    @GetMapping("/candidate-dashboard")
    @PreAuthorize("hasAnyRole('CANDIDATE', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getCandidateDashboard(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails user
    ) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Welcome to the Candidate Dashboard",
            "userId", user.getId(),
            "roles", user.getAuthorities()
        ));
    }

    @Operation(summary = "Recruiter Dashboard (test phân quyền)")
    @GetMapping("/recruiter-dashboard")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getRecruiterDashboard(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails user
    ) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Welcome to the Recruiter Dashboard",
            "userId", user.getId(),
            "roles", user.getAuthorities()
        ));
    }

    @Operation(summary = "Admin Dashboard (test phân quyền)")
    @GetMapping("/admin-dashboard")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> getAdminDashboard(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails user
    ) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Welcome to the Admin Dashboard",
            "userId", user.getId()
        ));
    }

    @Operation(summary = "Create Job Test (test permission-based access)")
    @PostMapping("/create-job-test")
    @PreAuthorize("hasAuthority('job_post:create') or hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> createJobTest(
        @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails user
    ) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Authorized: You have permission to create a job posting!",
            "userId", user.getId()
        ));
    }
}
