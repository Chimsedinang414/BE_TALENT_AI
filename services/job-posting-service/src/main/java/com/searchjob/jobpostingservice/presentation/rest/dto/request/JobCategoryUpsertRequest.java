package com.searchjob.jobpostingservice.presentation.rest.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record JobCategoryUpsertRequest(
        @NotBlank @Size(max = 100) String categoryName,
        @Size(max = 1000) String description,
        @Positive Long industryId,
        Boolean isActive) {
    public JobCategoryUpsertRequest {
        if (categoryName != null) categoryName = categoryName.strip();
        if (description != null) description = description.strip();
        if (isActive == null) isActive = true;
    }

    public com.searchjob.jobpostingservice.application.command.JobCategoryUpsertRequest toApplication() {
        return new com.searchjob.jobpostingservice.application.command.JobCategoryUpsertRequest(categoryName(), description(), industryId(), isActive());
    }
}
