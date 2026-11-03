package com.searchjob.subscription.controller;

import com.searchjob.subscription.dto.response.ErrorResponse;
import com.searchjob.subscription.dto.response.SubscriptionResponse;
import com.searchjob.subscription.service.SubscriptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/subscriptions")
@Tag(name = "Subscriptions", description = "Endpoints quản lý gói thuê bao của nhà tuyển dụng")
@SecurityRequirement(name = "Bearer Authentication")
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    public SubscriptionController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @GetMapping("/me")
    @Operation(summary = "Lấy thông tin gói dịch vụ hiện tại và hạn mức (Quotas) còn lại của nhà tuyển dụng")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Thông tin thuê bao và hạn mức",
                    content = @Content(schema = @Schema(implementation = SubscriptionResponse.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_RECRUITER hoặc ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<SubscriptionResponse> getMySubscription(Authentication authentication) {
        UUID userId = (UUID) authentication.getPrincipal();
        SubscriptionResponse response = subscriptionService.getCurrentSubscription(userId);
        return ResponseEntity.ok(response);
    }
}

