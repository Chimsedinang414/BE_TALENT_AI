package com.searchjob.jobpostingservice.application.service;

import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.port.*;
import java.io.Serializable;
import java.util.List;

public class CatalogService implements com.searchjob.jobpostingservice.application.usecase.CatalogUseCase {
    private final JobCategoryRepository categories;
    private final SkillRepository skills;
    public record CategoryResponse(Long categoryId, String categoryName, String description) implements Serializable {}
    public record SkillResponse(Long skillId, String skillName) {}
    public CatalogService(JobCategoryRepository categories, SkillRepository skills) { this.categories = categories; this.skills = skills; }

    public List<CategoryResponse> categories() {
        return categories.findActive().stream()
                .map(c -> new CategoryResponse(c.getCategoryId(), c.getCategoryName(), c.getDescription())).toList();
    }
    public PageResponse<SkillResponse> skills(String keyword, int page, int size) {
        return skills.search(keyword.strip(), page, size)
                .map(s -> new SkillResponse(s.getSkillId(), s.getSkillName()));
    }
}
