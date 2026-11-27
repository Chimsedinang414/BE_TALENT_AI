package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.service.JobLocationService;

import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.port.*;
import org.springframework.stereotype.Service;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.transaction.annotation.Transactional;
import com.searchjob.jobpostingservice.application.port.CompanyVisibilityPort;
import java.time.*;
import java.util.*;
import com.searchjob.jobpostingservice.application.service.JobPostService;

/** Spring transaction/cache boundary around the framework-independent application service. */
@Service
@Transactional(readOnly = true)
public class ManagedJobPostService extends JobPostService {
    public ManagedJobPostService(JobPostRepository jobs, JobCategoryRepository categories, SkillRepository skills,
                          CompanyVisibilityPort visibility, Clock clock, JobLocationService jobLocations) { super(jobs, categories, skills, visibility, clock, jobLocations); }

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public JobPostResponse createDraft(UUID userId, CompanyPort.Company company, JobPostCreationRequest request) { return super.createDraft(userId, company, request); }

    @Override
    public JobPostResponse getOwn(UUID id, UUID companyId) { return super.getOwn(id, companyId); }

    @Override
    public PageResponse<JobPostResponse> listOwn(UUID companyId, PostStatus status, JobSearchRequest filter) { return super.listOwn(companyId, status, filter); }

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public JobPostResponse update(UUID id, CompanyPort.Company company, JobPostUpdateRequest request) { return super.update(id, company, request); }

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public JobPostResponse command(UUID id, CompanyPort.Company company, String command, JobCommandRequest request) { return super.command(id, company, command, request); }

    @Override
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public void delete(UUID id, UUID companyId, long expectedVersion) { super.delete(id, companyId, expectedVersion); }

    @Override
    @org.springframework.cache.annotation.Cacheable(cacheNames = "jobSearch", key = "{#filter.keyword,#filter.categoryId,#filter.location,#filter.provinceId,#filter.wardId,#filter.salaryMin,#filter.salaryMax,#filter.salaryCurrency,#filter.isSalaryNegotiable,#filter.experienceLevel,#filter.jobType,#filter.workMode,#filter.companyId,#filter.page,#filter.size,#filter.sort}")
    public PageResponse<JobSummaryResponse> search(JobSearchRequest filter) { return super.search(filter); }

    @Override
    public PublicJobResponse getPublic(UUID id) { return super.getPublic(id); }

    @Override
    public JobPost visible(UUID id, Instant now) { return super.visible(id, now); }
}
