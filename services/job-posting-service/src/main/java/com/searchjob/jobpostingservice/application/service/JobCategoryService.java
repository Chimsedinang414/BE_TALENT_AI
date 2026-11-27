package com.searchjob.jobpostingservice.application.service;

import static com.searchjob.jobpostingservice.application.exception.JobException.FailureType.*;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.command.JobCategoryUpsertRequest;
import com.searchjob.jobpostingservice.application.result.AdminJobCategoryResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.domain.model.JobCategory;
import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.JobCategoryRepository;
import com.searchjob.jobpostingservice.application.port.JobPostRepository;
import com.searchjob.jobpostingservice.application.port.CacheInvalidationPort;
import com.searchjob.jobpostingservice.application.port.IndustryStatePort;

import java.util.HashMap;
import java.util.Map;

public class JobCategoryService implements com.searchjob.jobpostingservice.application.usecase.JobCategoryUseCase {
    private final JobCategoryRepository categories;
    private final JobPostRepository jobs;
    private final CompanyPort company;
    private final IndustryStatePort industries;
    private final CacheInvalidationPort caches;

    public JobCategoryService(JobCategoryRepository categories, JobPostRepository jobs, CompanyPort company,
                              IndustryStatePort industries, CacheInvalidationPort caches) {
        this.categories = categories;
        this.jobs = jobs;
        this.company = company;
        this.industries = industries;
        this.caches = caches;
    }

    public PageResponse<AdminJobCategoryResponse> list(String q, Long industryId, Boolean active, int page, int size) {
        var result = categories.search(q, industryId, active, page, size);
        // A single company request per page avoids looking up the parent separately for every row.
        Map<Long, String> names = industryNames(result.items().stream().anyMatch(c -> c.getIndustryId() != null));
        return result.map(c -> response(c, names.get(c.getIndustryId())));
    }

    public AdminJobCategoryResponse get(Long id) {
        var category = require(id);
        return response(category, industryNames(category.getIndustryId() != null).get(category.getIndustryId()));
    }

    public AdminJobCategoryResponse create(JobCategoryUpsertRequest request) {
        if (categories.existsByCategoryNameIgnoreCase(request.categoryName())) throw duplicate();
        var category = new JobCategory();
        String industryName = apply(category, request);
        var saved = categories.saveAndFlush(category);
        invalidateAfterCommit();
        return response(saved, industryName);
    }

    public AdminJobCategoryResponse update(Long id, JobCategoryUpsertRequest request) {
        var category = require(id);
        if (categories.existsByCategoryNameIgnoreCaseAndCategoryIdNot(request.categoryName(), id)) throw duplicate();
        String industryName = apply(category, request);
        var saved = categories.saveAndFlush(category);
        invalidateAfterCommit();
        return response(saved, industryName);
    }

    public void delete(Long id) {
        var category = require(id);
        if (jobs.existsByCategory_CategoryId(id)) {
            throw new JobException(CONFLICT, "CATEGORY_IN_USE", "Category is used by a job and cannot be deleted");
        }
        categories.delete(category);
        categories.flush();
        invalidateAfterCommit();
    }

    public void detachDeletedIndustry(Long industryId) {
        lockIndustry(industryId);
        industries.markDeleted(industryId);
        categories.detachIndustry(industryId);
        invalidateAfterCommit();
    }

    private String apply(JobCategory category, JobCategoryUpsertRequest request) {
        String name = null;
        if (request.industryId() != null) {
            // Serialize assignments and delete events for this industry across job-service instances.
            lockIndustry(request.industryId());
            if (industries.isDeleted(request.industryId())) {
                throw new JobException(INVALID_INPUT, "INDUSTRY_NOT_FOUND", "Industry does not exist", "industryId");
            }
            name = company.getIndustry(request.industryId()).name();
        }
        category.setCategoryName(request.categoryName());
        category.setDescription(request.description());
        category.setIndustryId(request.industryId());
        category.setActive(request.isActive());
        return name;
    }

    private void lockIndustry(Long id) {
        industries.lockIndustry(id);
    }

    private Map<Long, String> industryNames(boolean needed) {
        Map<Long, String> names = new HashMap<>();
        if (needed) company.getIndustries().forEach(i -> names.put(i.id(), i.name()));
        return names;
    }

    private JobCategory require(Long id) {
        return categories.findById(id).orElseThrow(() ->
                new JobException(NOT_FOUND, "CATEGORY_NOT_FOUND", "Category not found"));
    }

    private static JobException duplicate() {
        return new JobException(CONFLICT, "CATEGORY_ALREADY_EXISTS", "Category name already exists", "categoryName");
    }

    private static AdminJobCategoryResponse response(JobCategory c, String industryName) {
        return new AdminJobCategoryResponse(c.getCategoryId(), c.getCategoryName(), c.getDescription(),
                c.getIndustryId(), industryName, c.isActive());
    }

    private void invalidateAfterCommit() {
        caches.invalidateAfterCommit("jobCatalog", "jobSearch");
    }
}
