package com.searchjob.subscription.controller;

import com.searchjob.subscription.dto.request.UsageConsumeRequest;
import com.searchjob.subscription.dto.response.ErrorResponse;
import com.searchjob.subscription.dto.response.UsageConsumeResponse;
import com.searchjob.subscription.service.SubscriptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/internal/subscriptions/usage")
@Tag(name = "Internal Quotas", description = "Endpoints nội bộ giữa các microservices để kiểm tra và trừ hạn mức")
public class InternalUsageController {

    private final SubscriptionService subscriptionService;

    public InternalUsageController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @PostMapping("/consume")
    @Operation(summary = "Kiểm tra và trừ hạn mức sử dụng tính năng (Dành cho job-posting-service / candidate search)",
               description = "Nếu còn hạn mức, trả về 200 OK kèm số lượng còn lại. Nếu hết hạn mức, trả về 403 QUOTA_EXCEEDED.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Hạn mức hợp lệ và đã được trừ",
                    content = @Content(schema = @Schema(implementation = UsageConsumeResponse.class))),
            @ApiResponse(responseCode = "400", description = "Dữ liệu đầu vào không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Đã dùng hết hạn mức của gói (QUOTA_EXCEEDED)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<UsageConsumeResponse> consumeUsage(@Valid @RequestBody UsageConsumeRequest request) {
        UsageConsumeResponse response = subscriptionService.consumeUsage(
                request.userId(),
                request.featureKey(),
                request.getEffectiveQuantity()
        );
        return ResponseEntity.ok(response);
    }
}

