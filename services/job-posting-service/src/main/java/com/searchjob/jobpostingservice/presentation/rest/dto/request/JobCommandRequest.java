package com.searchjob.jobpostingservice.presentation.rest.dto.request;

import jakarta.validation.constraints.*;

public record JobCommandRequest(@NotNull @PositiveOrZero Long version, @Size(max = 500) String reason) {
    public com.searchjob.jobpostingservice.application.command.JobCommandRequest toApplication() {
        return new com.searchjob.jobpostingservice.application.command.JobCommandRequest(version(), reason());
    }
}
