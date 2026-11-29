package com.searchjob.notification.adapter.in.web;

import com.searchjob.notification.domain.port.in.NotificationUseCase;
import com.searchjob.notification.dto.CreateNotificationRequest;
import com.searchjob.notification.dto.NotificationListResponse;
import com.searchjob.notification.dto.NotificationResponse;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.exception.ErrorResponse;
import com.searchjob.notification.security.NotificationPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Inbound web adapter for notification queries and actions.
 *
 * <p>Security fix [C-04-ntf]: POST /api/v1/notifications is restricted to ROLE_ADMIN
 * both here and in {@link com.searchjob.notification.security.SecurityConfig}.
 */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications", description = "Quản lý thông báo in-app, đánh dấu đã đọc và thống kê số lượng chưa đọc")
@SecurityRequirement(name = "Bearer Authentication")
public class NotificationController {

    private final NotificationUseCase service;

    public NotificationController(NotificationUseCase service) {
        this.service = service;
    }

    @Operation(
            summary = "Lấy danh sách thông báo của người dùng",
            description = "Trả về danh sách thông báo của tài khoản đang đăng nhập, hỗ trợ phân trang và lọc theo trạng thái chưa đọc (unreadOnly)."
    )
    @ApiResponse(responseCode = "200", description = "Lấy danh sách thông báo thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc token không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public Map<String, Object> list(
            @Parameter(hidden = true) @AuthenticationPrincipal NotificationPrincipal principal,
            @Parameter(description = "Chỉ lấy thông báo chưa đọc (true/false)") @RequestParam(value = "unreadOnly", required = false) Boolean unreadOnly,
            @Parameter(description = "Chỉ số trang (bắt đầu từ 0)") @RequestParam(value = "page", defaultValue = "0") int page,
            @Parameter(description = "Số lượng mục mỗi trang (tối đa 100)") @RequestParam(value = "size", defaultValue = "20") int size) {
        NotificationListResponse response = service.getNotifications(principal.userId(), unreadOnly, page, size);
        return Map.of("success", true, "data", response);
    }

    @Operation(
            summary = "Lấy số lượng thông báo chưa đọc",
            description = "Trả về tổng số thông báo chưa đọc của người dùng hiện tại để hiển thị badge trên giao diện chuông thông báo."
    )
    @ApiResponse(responseCode = "200", description = "Lấy số lượng chưa đọc thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/unread-count")
    public Map<String, Object> unreadCount(
            @Parameter(hidden = true) @AuthenticationPrincipal NotificationPrincipal principal) {
        long count = service.getUnreadCount(principal.userId());
        return Map.of("success", true, "data", Map.of("unreadCount", count));
    }

    @Operation(
            summary = "Đánh dấu một thông báo đã đọc",
            description = "Chuyển trạng thái thông báo chỉ định thành đã đọc (read = true) kèm thời gian readAt."
    )
    @ApiResponse(responseCode = "200", description = "Đánh dấu đã đọc thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Thông báo không tồn tại hoặc không thuộc quyền sở hữu", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PatchMapping("/{id}/read")
    public Map<String, Object> markAsRead(
            @Parameter(hidden = true) @AuthenticationPrincipal NotificationPrincipal principal,
            @Parameter(description = "Mã định danh của thông báo", example = "672d5b1234567890abcdef12")
            @PathVariable String id) {
        NotificationResponse updated = service.markAsRead(principal.userId(), id);
        return Map.of("success", true, "data", updated);
    }

    @Operation(
            summary = "Đánh dấu tất cả thông báo đã đọc",
            description = "Đánh dấu toàn bộ thông báo chưa đọc của người dùng hiện tại thành đã đọc."
    )
    @ApiResponse(responseCode = "200", description = "Đánh dấu tất cả đã đọc thành công")
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PatchMapping("/read-all")
    public Map<String, Object> markAllAsRead(
            @Parameter(hidden = true) @AuthenticationPrincipal NotificationPrincipal principal) {
        long updatedCount = service.markAllAsRead(principal.userId());
        return Map.of("success", true, "data", Map.of("markedCount", updatedCount));
    }

    @Operation(
            summary = "Tạo thông báo mới (Nội bộ / Admin / Service)",
            description = "Tạo và gửi một thông báo mới tới người nhận chỉ định qua kênh in-app hoặc email. Yêu cầu quyền ROLE_ADMIN."
    )
    @ApiResponse(responseCode = "201", description = "Tạo thông báo thành công")
    @ApiResponse(responseCode = "400", description = "Dữ liệu yêu cầu không hợp lệ", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Chưa xác thực", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Không có quyền ADMIN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> create(
            @Valid @RequestBody CreateNotificationRequest request) {
        Notification notification = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("success", true, "data", NotificationResponse.from(notification)));
    }
}
