package com.searchjob.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "Danh sách thông báo trả về kèm phân trang và số lượng chưa đọc")
public record NotificationListResponse(
        @Schema(description = "Danh sách các thông báo")
        List<NotificationResponse> items,

        @Schema(description = "Tổng số thông báo", example = "42")
        long totalItems,

        @Schema(description = "Tổng số trang", example = "5")
        int totalPages,

        @Schema(description = "Trang hiện tại (bắt đầu từ 0)", example = "0")
        int currentPage,

        @Schema(description = "Tổng số thông báo chưa đọc", example = "3")
        long unreadCount
) {}

