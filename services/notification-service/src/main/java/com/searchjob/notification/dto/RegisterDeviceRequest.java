package com.searchjob.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterDeviceRequest(
        @Schema(description = "Token FCM gốc của Android, không dùng Expo Push Token", accessMode = Schema.AccessMode.WRITE_ONLY)
        @NotBlank @Size(max = 4096) String token,
        @Schema(example = "ANDROID")
        @NotBlank String platform,
        @Schema(description = "UUID tạo một lần cho mỗi bản cài đặt. Gửi lại cùng UUID khi đổi token.",
                example = "c2be6492-0f00-44c6-a8b9-38f232f31c04")
        @Pattern(regexp = "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        String installationId) {
}
