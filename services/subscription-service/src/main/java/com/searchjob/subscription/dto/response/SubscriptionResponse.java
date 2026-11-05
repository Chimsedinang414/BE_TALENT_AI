package com.searchjob.subscription.dto.response;

import com.searchjob.subscription.entity.Subscription;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

@Schema(description = "Thông tin thuê bao và hạn mức hiện tại của nhà tuyển dụng")
public record SubscriptionResponse(
        @Schema(description = "ID bản ghi thuê bao", example = "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d")
        UUID subscriptionId,

        @Schema(description = "Thông tin tóm tắt của gói")
        PlanSummary plan,

        @Schema(description = "Trạng thái thuê bao (ACTIVE, EXPIRED, CANCELLED)", example = "ACTIVE")
        String status,

        @Schema(description = "Thời điểm bắt đầu hiệu lực")
        Instant startedAt,

        @Schema(description = "Thời điểm hết hạn gói")
        Instant expiresAt,

        @Schema(description = "Số ngày còn lại của gói", example = "28")
        long daysRemaining,

        @Schema(description = "Bảng hạn mức chi tiết cho từng tính năng")
        Map<String, QuotaInfo> quotas
) {
    public record PlanSummary(
            @Schema(description = "Mã gói", example = "BASIC")
            String code,

            @Schema(description = "Tên gói", example = "Gói Tiêu Chuẩn (Basic)")
            String name
    ) {}

    public static SubscriptionResponse of(Subscription subscription, Map<String, QuotaInfo> quotas) {
        long days = 0;
        if (subscription.getExpiresAt() != null) {
            long seconds = ChronoUnit.SECONDS.between(Instant.now(), subscription.getExpiresAt());
            days = Math.max(0, seconds / 86400L);
        }
        return new SubscriptionResponse(
                subscription.getId(),
                new PlanSummary(subscription.getPlan().getCode(), subscription.getPlan().getName()),
                subscription.getStatus().name(),
                subscription.getStartedAt(),
                subscription.getExpiresAt(),
                days,
                quotas
        );
    }
}

