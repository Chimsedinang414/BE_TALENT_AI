package com.searchjob.notification.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record EmailBounceEvent(
        @Email @NotBlank String email,
        @NotBlank String providerEventId,
        String reason) {
}
