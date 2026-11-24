package com.searchjob.jobpostingservice.service;

import com.searchjob.jobpostingservice.client.CompanyClient;
import com.searchjob.jobpostingservice.dto.request.JobCategoryUpsertRequest;
import com.searchjob.jobpostingservice.dto.response.AdminJobCategoryResponse;
import com.searchjob.jobpostingservice.dto.response.PageResponse;
import com.searchjob.jobpostingservice.entity.JobCategory;
import com.searchjob.jobpostingservice.exception.JobException;
import com.searchjob.jobpostingservice.repository.JobCategoryRepository;
import com.searchjob.jobpostingservice.repository.JobPostRepository;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class JobCategoryService {
    private final JobCategoryRepository categories;
    private final JobPostRepository jobs;
    private final CompanyClient company;
    private final JdbcTemplate jdbc;
    private final CacheManager caches;

    public JobCategoryService(JobCategoryRepository categories, JobPostRepository jobs, CompanyClient company,
                              JdbcTemplate jdbc, CacheManager caches) {
        this.categories = categories;
        this.jobs = jobs;
        this.company = company;
        this.jdbc = jdbc;
        this.caches = caches;
    }

    public PageResponse<AdminJobCategoryResponse> list(String q, Long industryId, Boolean active, int page, int size) {
        String pattern = "%" + q.strip().toLowerCase(Locale.ROOT).replace("!", "!!")
                .replace("%", "!%").replace("_", "!_") + "%";
        Specification<JobCategory> filter = (root, query, cb) -> cb.like(cb.lower(root.get("categoryName")), pattern, '!');
        if (industryId != null) filter = filter.and((root, query, cb) -> cb.equal(root.get("industryId"), industryId));
        if (active != null) filter = filter.and((root, query, cb) -> cb.equal(root.get("isActive"), active));
        var result = categories.findAll(filter, PageRequest.of(page, size, Sort.by("categoryName", "categoryId")));
        // A single company request per page avoids looking up the parent separately for every row.
        Map<Long, String> names = industryNames(result.stream().anyMatch(c -> c.getIndustryId() != null));
        return PageResponse.from(result.map(c -> response(c, names.get(c.getIndustryId()))));
    }

    public AdminJobCategoryResponse get(Long id) {
        var category = require(id);
        return response(category, industryNames(category.getIndustryId() != null).get(category.getIndustryId()));
    }

    @Transactional
    public AdminJobCategoryResponse create(JobCategoryUpsertRequest request) {
        if (categories.existsByCategoryNameIgnoreCase(request.categoryName())) throw duplicate();
        var category = new JobCategory();
        String industryName = apply(category, request);
        var saved = categories.saveAndFlush(category);
        invalidateAfterCommit();
        return response(saved, industryName);
    }

    @Transactional
    public AdminJobCategoryResponse update(Long id, JobCategoryUpsertRequest request) {
        var category = require(id);
        if (categories.existsByCategoryNameIgnoreCaseAndCategoryIdNot(request.categoryName(), id)) throw duplicate();
        String industryName = apply(category, request);
        var saved = categories.saveAndFlush(category);
        invalidateAfterCommit();
        return response(saved, industryName);
    }

    @Transactional
    public void delete(Long id) {
        var category = require(id);
        if (jobs.existsByCategory_CategoryId(id)) {
            throw new JobException(HttpStatus.CONFLICT, "CATEGORY_IN_USE", "Category is used by a job and cannot be deleted");
        }
        categories.delete(category);
        categories.flush();
        invalidateAfterCommit();
    }

    @Transactional
    public void detachDeletedIndustry(Long industryId) {
        lockIndustry(industryId);
        jdbc.update("INSERT INTO jobs.deleted_industries(industry_id) VALUES (?) ON CONFLICT DO NOTHING", industryId);
        categories.detachIndustry(industryId);
        invalidateAfterCommit();
    }

    private String apply(JobCategory category, JobCategoryUpsertRequest request) {
        String name = null;
        if (request.industryId() != null) {
            // Serialize assignments and delete events for this industry across job-service instances.
            lockIndustry(request.industryId());
            if (Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM jobs.deleted_industries WHERE industry_id = ?)", Boolean.class, request.industryId()))) {
                throw new JobException(HttpStatus.BAD_REQUEST, "INDUSTRY_NOT_FOUND", "Industry does not exist", "industryId");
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
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", "jobs.industry:" + id);
    }

    private Map<Long, String> industryNames(boolean needed) {
        Map<Long, String> names = new HashMap<>();
        if (needed) company.getIndustries().forEach(i -> names.put(i.id(), i.name()));
        return names;
    }

    private JobCategory require(Long id) {
        return categories.findById(id).orElseThrow(() ->
                new JobException(HttpStatus.NOT_FOUND, "CATEGORY_NOT_FOUND", "Category not found"));
    }

    private static JobException duplicate() {
        return new JobException(HttpStatus.CONFLICT, "CATEGORY_ALREADY_EXISTS", "Category name already exists", "categoryName");
    }

    private static AdminJobCategoryResponse response(JobCategory c, String industryName) {
        return new AdminJobCategoryResponse(c.getCategoryId(), c.getCategoryName(), c.getDescription(),
                c.getIndustryId(), industryName, c.isActive());
    }

    private void invalidateAfterCommit() {
        Runnable clear = () -> {
            for (String name : new String[]{"jobCatalog", "jobSearch"}) {
                var cache = caches.getCache(name);
                if (cache != null) cache.clear();
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { clear.run(); }
            });
        } else clear.run();
    }
}
