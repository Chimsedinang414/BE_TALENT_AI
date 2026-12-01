package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.port.*;
import org.springframework.stereotype.Service;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import com.searchjob.jobpostingservice.application.service.CatalogService;

/** Spring transaction/cache boundary around the framework-independent application service. */
@Service
@Transactional(readOnly = true)
public class ManagedCatalogService extends CatalogService {
    public ManagedCatalogService(JobCategoryRepository categories, SkillRepository skills) { super(categories, skills); }

    @Override
    @org.springframework.cache.annotation.Cacheable(cacheNames = "jobCatalog", key = "'categories'")
    public List<CategoryResponse> categories() { return super.categories(); }

    @Override
    public PageResponse<SkillResponse> skills(String keyword, int page, int size) { return super.skills(keyword, page, size); }
}
