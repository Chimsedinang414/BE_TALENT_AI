package com.searchjob.jobpostingservice.application.command;

public record JobCategoryUpsertRequest(
        String categoryName,
        String description,
        Long industryId,
        Boolean isActive) {
    public JobCategoryUpsertRequest {
        if (categoryName != null) categoryName = categoryName.strip();
        if (description != null) description = description.strip();
        if (isActive == null) isActive = true;
    }
}
