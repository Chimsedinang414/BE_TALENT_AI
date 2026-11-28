package com.searchjob.subscription.adapter.in.web;

import com.searchjob.subscription.domain.model.SubscriptionView;
import com.searchjob.subscription.domain.port.in.SubscriptionUseCase;
import com.searchjob.subscription.dto.response.SubscriptionResponse;
import com.searchjob.subscription.security.JwtAuthenticationFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

/**
 * Inbound web adapter for Subscription use cases.
 * Replaces legacy {@link com.searchjob.subscription.controller.SubscriptionController}.
 */
@RestController
@RequestMapping("/api/v1/subscriptions")
@Tag(name = "Subscriptions", description = "Endpoints quản lý gói thuê bao của nhà tuyển dụng")
@SecurityRequirement(name = "Bearer Authentication")
public class SubscriptionWebAdapter {

    private final SubscriptionUseCase subscriptionUseCase;

    public SubscriptionWebAdapter(SubscriptionUseCase subscriptionUseCase) {
        this.subscriptionUseCase = subscriptionUseCase;
    }

    @GetMapping("/me")
    @Operation(summary = "Lấy thông tin gói dịch vụ hiện tại và hạn mức còn lại")
    public ResponseEntity<SubscriptionResponse> getMySubscription(Authentication authentication) {
        UUID userId = extractUserId(authentication);
        SubscriptionView view = subscriptionUseCase.getCurrentSubscription(userId);
        return ResponseEntity.ok(toResponse(view));
    }

    private UUID extractUserId(Authentication authentication) {
        Object principal = authentication.getPrincipal();
        if (principal instanceof UUID uuid) return uuid;
        return UUID.fromString(principal.toString());
    }

    private SubscriptionResponse toResponse(SubscriptionView view) {
        long daysRemaining = view.expiresAt() != null
                ? Math.max(0, ChronoUnit.SECONDS.between(Instant.now(), view.expiresAt()) / 86400L)
                : 0;

        // Convert domain QuotaDetail map to response QuotaInfo map
        Map<String, com.searchjob.subscription.dto.response.QuotaInfo> quotaInfoMap = new java.util.LinkedHashMap<>();
        view.quotas().forEach((key, detail) -> {
            if (Boolean.TRUE.equals(detail.limit()) || Boolean.FALSE.equals(detail.limit())) {
                quotaInfoMap.put(key, new com.searchjob.subscription.dto.response.QuotaInfo(
                        detail.limit(), detail.used(), detail.remaining()));
            } else {
                quotaInfoMap.put(key, new com.searchjob.subscription.dto.response.QuotaInfo(
                        detail.limit(), detail.used(), detail.remaining()));
            }
        });

        return new SubscriptionResponse(
                view.id(),
                new SubscriptionResponse.PlanSummary(view.planCode(), view.planName()),
                view.status().name(),
                view.startedAt(),
                view.expiresAt(),
                daysRemaining,
                quotaInfoMap
        );
    }
}
