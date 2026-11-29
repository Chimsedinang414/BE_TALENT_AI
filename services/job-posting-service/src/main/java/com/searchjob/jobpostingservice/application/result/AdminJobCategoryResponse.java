package com.searchjob.jobpostingservice.application.result;

public record AdminJobCategoryResponse(Long categoryId, String categoryName, String description,
                                       Long industryId, String industryName, boolean isActive) {}
