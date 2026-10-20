package com.searchjob.auth.controller;

import com.searchjob.auth.dto.request.*;
import com.searchjob.auth.dto.response.AuthResponse;
import com.searchjob.auth.dto.response.CheckPermissionResponse;
import com.searchjob.auth.dto.response.TokenResponse;
import com.searchjob.auth.dto.response.UserResponse;
import com.searchjob.auth.security.userdetails.CustomUserDetails;
import com.searchjob.auth.service.AuthService;
import com.searchjob.auth.service.PasswordService;
import com.searchjob.auth.service.RbacService;
import com.searchjob.auth.service.SocialAuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RbacService rbacService;
    private final PasswordService passwordService;
    private final SocialAuthService socialAuthService;

    public AuthController(
        AuthService authService,
        RbacService rbacService,
        PasswordService passwordService,
        SocialAuthService socialAuthService
    ) {
        this.authService = authService;
        this.rbacService = rbacService;
        this.passwordService = passwordService;
        this.socialAuthService = socialAuthService;
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody RegisterRequest request) {
        AuthResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
            "success", true,
            "data", response
        ));
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", response
        ));
    }

    @PostMapping("/social-login")
    public ResponseEntity<Map<String, Object>> socialLogin(@Valid @RequestBody SocialLoginRequest request) {
        AuthResponse response = socialAuthService.loginWithSocial(request);
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", response
        ));
    }

    @PostMapping("/refresh")
    public ResponseEntity<Map<String, Object>> refreshToken(@Valid @RequestBody RefreshTokenRequest request) {
        TokenResponse tokens = authService.refreshToken(request);
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", Map.of("tokens", tokens)
        ));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(@Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(request.getRefreshToken());
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Logged out successfully"
        ));
    }

    @PostMapping("/change-password")
    public ResponseEntity<Map<String, Object>> changePassword(
        @AuthenticationPrincipal CustomUserDetails userDetails,
        @Valid @RequestBody ChangePasswordRequest request
    ) {
        passwordService.changePassword(userDetails.getId(), request);
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Password changed successfully. Please log in with your new password."
        ));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, Object>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        Optional<String> resetTokenOpt = passwordService.requestPasswordReset(request);
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("message", "If an account exists with that email, password reset instructions have been sent.");
        resetTokenOpt.ifPresent(token -> response.put("resetToken", token));

        return ResponseEntity.ok(response);
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, Object>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordService.resetPassword(request);
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Password has been reset successfully. Please log in with your new password."
        ));
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> getProfile(@AuthenticationPrincipal CustomUserDetails userDetails) {
        UserResponse profile = authService.getProfile(userDetails.getId());
        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", Map.of("profile", profile)
        ));
    }

    @PostMapping("/check-permission")
    public ResponseEntity<Map<String, Object>> checkPermission(@Valid @RequestBody CheckPermissionRequest request) {
        boolean allowed = rbacService.checkPermission(request.getUserId(), request.getResource(), request.getAction());
        CheckPermissionResponse response = CheckPermissionResponse.builder()
            .allowed(allowed)
            .reason(allowed ? null : "User lacks permission '" + request.getResource() + ":" + request.getAction() + "'")
            .build();

        return ResponseEntity.ok(Map.of(
            "success", true,
            "data", response
        ));
    }

    @GetMapping("/candidate-dashboard")
    @PreAuthorize("hasAnyRole('CANDIDATE', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getCandidateDashboard(@AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Welcome to the Candidate Dashboard",
            "userId", user.getId(),
            "roles", user.getAuthorities()
        ));
    }

    @GetMapping("/recruiter-dashboard")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getRecruiterDashboard(@AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Welcome to the Recruiter Dashboard",
            "userId", user.getId(),
            "roles", user.getAuthorities()
        ));
    }

    @GetMapping("/admin-dashboard")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> getAdminDashboard(@AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Welcome to the Admin Dashboard",
            "userId", user.getId()
        ));
    }

    @PostMapping("/create-job-test")
    @PreAuthorize("hasAuthority('job_post:create') or hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> createJobTest(@AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(Map.of(
            "success", true,
            "message", "Authorized: You have permission to create a job posting!",
            "userId", user.getId()
        ));
    }
}
