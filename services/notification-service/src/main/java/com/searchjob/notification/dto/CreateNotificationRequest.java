package com.searchjob.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;

@Schema(description = "Yêu cầu tạo thông báo mới")
public record CreateNotificationRequest(
        @Schema(description = "Mã định danh người nhận", example = "usr_12345")
        @NotBlank(message = "Mã người nhận không được để trống")
        String recipientId,

        @Schema(description = "Email người nhận (để gửi thông báo qua email)", example = "candidate@example.com")
        String recipientEmail,

        @Schema(description = "Mã loại thông báo", example = "application_submitted")
        @NotBlank(message = "Loại thông báo không được để trống")
        String type,

        @Schema(description = "Kênh gửi (in_app, email, in_app_and_email)", example = "in_app_and_email")
        String channel,

        @Schema(description = "Tiêu đề thông báo", example = "Nộp hồ sơ thành công")
        @NotBlank(message = "Tiêu đề không được để trống")
        String subject,

        @Schema(description = "Nội dung chi tiết thông báo", example = "Bạn đã nộp CV ứng tuyển vị trí Senior Java Developer thành công.")
        @NotBlank(message = "Nội dung không được để trống")
        String body,

        @Schema(description = "Đường dẫn liên kết khi nhấn vào thông báo", example = "/applications/app_123")
        String actionUrl,

        @Schema(description = "Dữ liệu bổ sung đính kèm")
        Map<String, Object> metadata
) {}

