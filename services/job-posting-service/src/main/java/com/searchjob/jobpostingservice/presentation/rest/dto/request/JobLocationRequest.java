package com.searchjob.jobpostingservice.presentation.rest.dto.request;

import jakarta.validation.constraints.*;

public record JobLocationRequest(@NotNull @Positive Long provinceId,
        @Positive Long wardId, @Size(max = 500) String addressLine) {
    public com.searchjob.jobpostingservice.application.command.JobLocationRequest toApplication() {
        return new com.searchjob.jobpostingservice.application.command.JobLocationRequest(provinceId(), wardId(), addressLine());
    }
}
