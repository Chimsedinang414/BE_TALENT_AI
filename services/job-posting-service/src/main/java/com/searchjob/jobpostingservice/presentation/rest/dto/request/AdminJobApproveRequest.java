package com.searchjob.jobpostingservice.presentation.rest.dto.request;

import jakarta.validation.constraints.Size;

public record AdminJobApproveRequest(
        @Size(max = 500, message = "Ghi chú không được vượt quá 500 ký tự")
        String reason
) {
}
