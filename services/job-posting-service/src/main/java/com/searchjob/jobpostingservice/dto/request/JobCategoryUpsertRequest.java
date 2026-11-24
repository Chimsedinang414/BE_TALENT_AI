package com.searchjob.jobpostingservice.dto.request;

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
}
