package com.searchjob.auth.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request body for admin moderation actions requiring a reason. */
public record AdminReasonRequest(
        @NotBlank(message = "Lý do không được để trống")
        @Size(min = 5, max = 500, message = "Lý do phải từ 5 đến 500 ký tự")
        String reason
) {
}
