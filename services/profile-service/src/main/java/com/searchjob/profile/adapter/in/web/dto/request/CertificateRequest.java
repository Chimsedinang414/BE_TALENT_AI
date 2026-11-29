package com.searchjob.profile.adapter.in.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

@Schema(description = "Dữ liệu yêu cầu thêm chứng chỉ nghề nghiệp của ứng viên")
public record CertificateRequest(
        @Schema(description = "Tên chứng chỉ nghề nghiệp", example = "AWS Certified Solutions Architect – Associate", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank @Size(max = 200) String name,

        @Schema(description = "Tổ chức cấp chứng chỉ", example = "Amazon Web Services")
        @Size(max = 200) String issuer,

        @Schema(description = "Mã số chứng chỉ (Credential ID)", example = "AWS-SAA-12345678")
        @Size(max = 200) String credentialId,

        @Schema(description = "Đường dẫn tra cứu / xác thực chứng chỉ trực tuyến", example = "https://www.credly.com/badges/sample-id")
        @Size(max = 1000) String credentialUrl,

        @Schema(description = "Thời gian cấp chứng chỉ (ISO-8601 UTC)", example = "2024-01-15T00:00:00Z")
        Instant issuedAt,

        @Schema(description = "Thời gian hết hạn của chứng chỉ (ISO-8601 UTC). Để null nếu vĩnh viễn", example = "2027-01-15T00:00:00Z")
        Instant expiresAt
) {}
