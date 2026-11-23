package com.searchjob.company.dto.response;

import com.searchjob.company.entity.ReportReason;
import com.searchjob.company.entity.ReportStatus;
import com.searchjob.company.entity.ReportTargetType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Thông tin chi tiết báo cáo vi phạm")
public record ReportResponse(
        @Schema(description = "ID báo cáo")
        UUID id,

        @Schema(description = "ID người dùng gửi báo cáo")
        UUID reporterUserId,

        @Schema(description = "Loại đối tượng (JOB hoặc COMPANY)", example = "JOB")
        ReportTargetType targetType,

        @Schema(description = "ID đối tượng bị báo cáo")
        String targetId,

        @Schema(description = "Tên hoặc tiêu đề đối tượng")
        String targetTitle,

        @Schema(description = "Lý do báo cáo", example = "FRAUD")
        ReportReason reason,

        @Schema(description = "Nội dung phản ánh")
        String description,

        @Schema(description = "Link tài liệu, bằng chứng đính kèm")
        String evidenceUrl,

        @Schema(description = "Trạng thái xử lý", example = "PENDING")
        ReportStatus status,

        @Schema(description = "Ghi chú của admin")
        String adminNote,

        @Schema(description = "ID admin đã xử lý")
        UUID resolvedBy,

        @Schema(description = "Thời gian xử lý")
        Instant resolvedAt,

        @Schema(description = "Thời gian gửi báo cáo")
        Instant createdAt,

        @Schema(description = "Thời gian cập nhật")
        Instant updatedAt
) {}
