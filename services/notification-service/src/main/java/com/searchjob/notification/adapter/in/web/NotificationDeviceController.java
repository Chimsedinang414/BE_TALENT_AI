package com.searchjob.notification.adapter.in.web;

import com.searchjob.notification.dto.RegisterDeviceRequest;
import com.searchjob.notification.security.NotificationPrincipal;
import com.searchjob.notification.service.NotificationDeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value = "/api/v1/notifications/devices", produces = "application/json")
@Tag(name = "Mobile push", description = "Quản lý thiết bị Android nhận thông báo FCM")
public class NotificationDeviceController {
    private final NotificationDeviceService devices;

    public NotificationDeviceController(NotificationDeviceService devices) {
        this.devices = devices;
    }

    public record Device(String id, String platform) {}
    public record Registered(boolean success, Device data) {}
    public record Removal(boolean removed) {}
    public record Unregistered(boolean success, Removal data) {}

    @PostMapping
    @Operation(summary = "Đăng ký hoặc cập nhật token FCM",
            description = "Lưu data.id để hủy trước khi đăng xuất. Nếu bỏ installationId, chỉ chống trùng theo token.")
    @ApiResponse(responseCode = "200", description = "Đăng ký thành công", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ hoặc nền tảng chưa hỗ trợ")
    @ApiResponse(responseCode = "409", description = "Token hoặc bản cài đặt đã liên kết với đăng ký khác")
    public Registered register(@Parameter(hidden = true) @AuthenticationPrincipal NotificationPrincipal principal,
                               @Valid @RequestBody RegisterDeviceRequest request) {
        var device = devices.register(principal.userId(), request);
        return new Registered(true, new Device(device.id, device.platform));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Hủy nhận thông báo trên một thiết bị trước khi đăng xuất")
    @ApiResponse(responseCode = "200", description = "Đã hủy đăng ký", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Không tìm thấy thiết bị thuộc tài khoản này")
    public Unregistered unregister(@Parameter(hidden = true) @AuthenticationPrincipal NotificationPrincipal principal,
                                   @Parameter(description = "data.id trả về khi đăng ký") @PathVariable String id) {
        devices.unregister(principal.userId(), id);
        return new Unregistered(true, new Removal(true));
    }
}
