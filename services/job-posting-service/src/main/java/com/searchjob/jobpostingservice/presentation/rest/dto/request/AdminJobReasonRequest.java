package com.searchjob.jobpostingservice.presentation.rest.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminJobReasonRequest(
        @NotBlank(message = "Lý do không được để trống")
        @Size(min = 5, max = 500, message = "Lý do phải từ 5 đến 500 ký tự")
        String reason
) {
}
