package com.searchjob.notification.dto;

import com.searchjob.notification.entity.Notification;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Map;

@Schema(description = "Thông tin chi tiết của một thông báo")
public record NotificationResponse(
        @Schema(description = "Mã thông báo", example = "672d5b1234567890abcdef12")
        String id,

        @Schema(description = "Mã người nhận", example = "usr_12345")
        String recipientId,

        @Schema(description = "Loại thông báo", example = "application_submitted")
        String type,

        @Schema(description = "Kênh gửi", example = "in_app")
        String channel,

        @Schema(description = "Trạng thái thông báo (sent, read, failed)", example = "sent")
        String status,

        @Schema(description = "Tiêu đề thông báo", example = "Nộp hồ sơ thành công")
        String subject,

        @Schema(description = "Nội dung thông báo", example = "Bạn đã nộp CV ứng tuyển vị trí Senior Java Developer thành công.")
        String body,

        @Schema(description = "Đường dẫn liên kết khi nhấn", example = "/applications/app_123")
        String actionUrl,

        @Schema(description = "Dữ liệu đính kèm")
        Map<String, Object> metadata,

        @Schema(description = "Đã đọc hay chưa", example = "false")
        boolean read,

        @Schema(description = "Thời gian đọc thông báo (ISO-8601 UTC)")
        Instant readAt,

        @Schema(description = "Thời gian tạo thông báo (ISO-8601 UTC)")
        Instant createdAt
) {
    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(
                n.id,
                n.recipientId,
                n.type,
                n.channel,
                n.status,
                n.subject,
                n.body,
                n.actionUrl,
                n.metadata,
                n.read,
                n.readAt,
                n.createdAt
        );
    }
}

