package com.searchjob.jobpostingservice.dto.response;

public record AdminJobCategoryResponse(Long categoryId, String categoryName, String description,
                                       Long industryId, String industryName, boolean isActive) {}
