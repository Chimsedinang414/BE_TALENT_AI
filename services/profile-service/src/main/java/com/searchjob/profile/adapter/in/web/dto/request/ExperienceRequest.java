package com.searchjob.profile.adapter.in.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

@Schema(description = "Dữ liệu yêu cầu thêm hoặc cập nhật kinh nghiệm làm việc của ứng viên")
public record ExperienceRequest(
        @Schema(description = "Tên công ty / doanh nghiệp", example = "Tech Global Solution", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank @Size(max = 200) String company,

        @Schema(description = "Chức danh / vị trí công việc đảm nhiệm", example = "Senior Backend Engineer", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank @Size(max = 200) String title,

        @Schema(description = "Địa điểm làm việc", example = "Hà Nội, Việt Nam (Hybrid)")
        @Size(max = 200) String location,

        @Schema(description = "Mô tả chi tiết trách nhiệm, công nghệ sử dụng và dự án đã tham gia", example = "Thiết kế và phát triển hệ thống microservices phục vụ hơn 100k CCU với Java, Spring Boot, Kafka và PostgreSQL.")
        @Size(max = 4000) String description,

        @Schema(description = "Thời gian bắt đầu công việc (ISO-8601 UTC)", example = "2023-07-01T00:00:00Z")
        Instant startDate,

        @Schema(description = "Thời gian kết thúc công việc (ISO-8601 UTC). Để null nếu đang làm việc tại đây", example = "2026-03-31T00:00:00Z")
        Instant endDate,

        @Schema(description = "Đánh dấu công việc hiện tại (đang làm việc)", example = "false")
        boolean current
) {}
