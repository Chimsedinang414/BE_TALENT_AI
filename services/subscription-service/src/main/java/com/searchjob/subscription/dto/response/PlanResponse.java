package com.searchjob.subscription.dto.response;

import com.searchjob.subscription.entity.Plan;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Schema(description = "Thông tin chi tiết gói dịch vụ tuyển dụng")
public record PlanResponse(
        @Schema(description = "ID gói dịch vụ", example = "4a7f01c8-8924-42b7-a38f-9a489d81d290")
        UUID id,

        @Schema(description = "Mã định danh gói", example = "BASIC")
        String code,

        @Schema(description = "Tên hiển thị của gói", example = "Gói Tiêu Chuẩn (Basic)")
        String name,

        @Schema(description = "Mô tả chi tiết quyền lợi", example = "Gói chuyên nghiệp đăng tối đa 10 tin tuyển dụng")
        String description,

        @Schema(description = "Giá gói cước (VND)", example = "499000")
        BigDecimal price,

        @Schema(description = "Đơn vị tiền tệ", example = "VND")
        String currency,

        @Schema(description = "Thời hạn gói (ngày)", example = "30")
        Integer durationDays,

        @Schema(description = "Danh sách quyền lợi và hạn mức cấu hình")
        Map<String, Object> features
) {
    /** Factory from domain model (Clean Architecture path). */
    public static PlanResponse from(com.searchjob.subscription.domain.model.PlanSummary summary) {
        Map<String, Object> featuresMap = new LinkedHashMap<>();
        if (summary.features() != null) {
            for (var f : summary.features()) {
                String val = f.limitValue();
                if ("true".equalsIgnoreCase(val) || "false".equalsIgnoreCase(val)) {
                    featuresMap.put(f.featureKey(), Boolean.parseBoolean(val));
                } else {
                    try {
                        featuresMap.put(f.featureKey(), Integer.parseInt(val));
                    } catch (NumberFormatException e) {
                        featuresMap.put(f.featureKey(), val);
                    }
                }
            }
        }
        return new PlanResponse(
                summary.id(), summary.code(), summary.name(), summary.description(),
                summary.price(), summary.currency(), summary.durationDays(), featuresMap);
    }

    public static PlanResponse from(Plan plan) {
        Map<String, Object> featuresMap = new LinkedHashMap<>();
        if (plan.getFeatures() != null) {
            for (var feature : plan.getFeatures()) {
                String val = feature.getLimitValue();
                if ("true".equalsIgnoreCase(val) || "false".equalsIgnoreCase(val)) {
                    featuresMap.put(feature.getFeatureKey(), Boolean.parseBoolean(val));
                } else {
                    try {
                        featuresMap.put(feature.getFeatureKey(), Integer.parseInt(val));
                    } catch (NumberFormatException e) {
                        featuresMap.put(feature.getFeatureKey(), val);
                    }
                }
            }
        }
        return new PlanResponse(
                plan.getId(),
                plan.getCode(),
                plan.getName(),
                plan.getDescription(),
                plan.getPrice(),
                plan.getCurrency(),
                plan.getDurationDays(),
                featuresMap
        );
    }
}

