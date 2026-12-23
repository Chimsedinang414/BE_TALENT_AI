package com.searchjob.subscription.adapter.in.web;

import com.searchjob.subscription.domain.model.UsageResult;
import com.searchjob.subscription.application.port.in.UsageUseCase;
import com.searchjob.subscription.dto.request.UsageConsumeRequest;
import com.searchjob.subscription.dto.response.ErrorResponse;
import com.searchjob.subscription.dto.response.UsageConsumeResponse;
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

/**
 * Inbound web adapter: internal quota consumption.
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
    @Operation(summary = "Kiểm tra và trừ hạn mức sử dụng tính năng (Dành cho job-posting-service / candidate search)",
               description = "Nếu còn hạn mức, trả về 200 OK kèm số lượng còn lại. referenceId tùy chọn giúp thao tác nghiệp vụ retry an toàn; cùng referenceId chỉ tiêu thụ quota một lần. Nếu hết hạn mức, trả về 403 QUOTA_EXCEEDED.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Hạn mức hợp lệ và đã được trừ",
                    content = @Content(schema = @Schema(implementation = UsageConsumeResponse.class))),
            @ApiResponse(responseCode = "400", description = "Dữ liệu đầu vào không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Đã dùng hết hạn mức của gói (QUOTA_EXCEEDED)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<UsageConsumeResponse> consumeUsage(@Valid @RequestBody UsageConsumeRequest request) {
        UsageResult result = usageUseCase.consumeUsage(
                request.userId(), request.featureKey(), request.getEffectiveQuantity(),
                request.referenceId());

        int limitInt = result.unlimited() ? -1 : result.limit();
        int remainingInt = result.unlimited() ? -1 : result.remaining();

        return ResponseEntity.ok(new UsageConsumeResponse(
                true, result.featureKey(), result.used(), limitInt, remainingInt));
    }
}
