package com.searchjob.company.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CompanyReasonRequest(
        @NotBlank(message = "Lý do không được để trống")
        @Size(min = 5, max = 500, message = "Lý do phải từ 5 đến 500 ký tự")
        String reason
) {
    public CompanyReasonRequest {
        reason = reason == null ? null : reason.strip();
    }
}
