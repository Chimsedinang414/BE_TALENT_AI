package com.searchjob.subscription.adapter.in.web;

import com.searchjob.subscription.domain.model.UsageResult;
import com.searchjob.subscription.domain.port.in.UsageUseCase;
import com.searchjob.subscription.dto.request.UsageConsumeRequest;
import com.searchjob.subscription.dto.response.UsageConsumeResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inbound web adapter: internal quota consumption.
 * Replaces legacy {@link com.searchjob.subscription.controller.InternalUsageController}.
 *
 * <p>Security: protected by {@link com.searchjob.subscription.adapter.in.security.InternalApiSecretFilter}
 * which enforces the X-Internal-Secret header. [Fix C-04-sub]
 */
@RestController
@RequestMapping("/api/v1/internal/subscriptions/usage")
@Tag(name = "Internal Quotas", description = "Endpoints nội bộ giữa các microservices để kiểm tra và trừ hạn mức")
public class InternalUsageWebAdapter {

    private final UsageUseCase usageUseCase;

    public InternalUsageWebAdapter(UsageUseCase usageUseCase) {
        this.usageUseCase = usageUseCase;
    }

    @PostMapping("/consume")
    @Operation(summary = "Kiểm tra và trừ hạn mức (Dành cho job-posting-service)")
    public ResponseEntity<UsageConsumeResponse> consumeUsage(@Valid @RequestBody UsageConsumeRequest request) {
        UsageResult result = usageUseCase.consumeUsage(
                request.userId(), request.featureKey(), request.getEffectiveQuantity());

        int limitInt = result.unlimited() ? -1 : result.limit();
        int remainingInt = result.unlimited() ? -1 : result.remaining();

        return ResponseEntity.ok(new UsageConsumeResponse(
                true, result.featureKey(),
                result.unlimited() ? 0 : (result.limit() - result.remaining()),
                limitInt, remainingInt));
    }
}
