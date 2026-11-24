package com.searchjob.jobpostingservice.service;

import com.searchjob.jobpostingservice.dto.response.PageResponse;
import com.searchjob.jobpostingservice.repository.*;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.transaction.annotation.Transactional;
import java.io.Serializable;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class CatalogService {
    private final JobCategoryRepository categories;
    private final SkillRepository skills;
    public record CategoryResponse(Long categoryId, String categoryName, String description) implements Serializable {}
    public record SkillResponse(Long skillId, String skillName) {}
    public CatalogService(JobCategoryRepository categories, SkillRepository skills) { this.categories = categories; this.skills = skills; }
    @Cacheable(cacheNames = "jobCatalog", key = "'categories'")
    public List<CategoryResponse> categories() {
        return categories.findByIsActiveTrue(Sort.by("categoryName", "categoryId")).stream()
                .map(c -> new CategoryResponse(c.getCategoryId(), c.getCategoryName(), c.getDescription())).toList();
    }
    public PageResponse<SkillResponse> skills(String keyword, int page, int size) {
        return PageResponse.from(skills.findBySkillNameContainingIgnoreCase(keyword.strip(), PageRequest.of(page, size, Sort.by("skillName", "skillId")))
                .map(s -> new SkillResponse(s.getSkillId(), s.getSkillName())));
    }
}
