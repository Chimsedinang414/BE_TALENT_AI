package com.searchjob.jobpostingservice.service;

import com.searchjob.jobpostingservice.client.CompanyClient;
import com.searchjob.jobpostingservice.dto.request.*;
import com.searchjob.jobpostingservice.dto.response.*;
import com.searchjob.jobpostingservice.entity.*;
import com.searchjob.jobpostingservice.exception.JobException;
import com.searchjob.jobpostingservice.repository.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class JobPostService {
    private final JobPostRepository jobs;
    private final JobCategoryRepository categories;
    private final SkillRepository skills;
    private final CompanyVisibilityService visibility;
    private final Clock clock;
    private final JobLocationService jobLocations;
    public JobPostService(JobPostRepository jobs, JobCategoryRepository categories, SkillRepository skills,
                          CompanyVisibilityService visibility, Clock clock, JobLocationService jobLocations) {
        this.jobs = jobs;
        this.categories = categories;
        this.skills = skills;
        this.visibility = visibility;
        this.clock = clock;
        this.jobLocations = jobLocations;
    }
    @Transactional
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public JobPostResponse createDraft(UUID userId, CompanyClient.Company company, JobPostCreationRequest request) {
        JobPost job = new JobPost();
        job.setCompanyId(company.id());
        job.setCreatedBy(userId);
        apply(job, request);
        return response(jobs.saveAndFlush(job));
    }
    public JobPostResponse getOwn(UUID id, UUID companyId) { return response(owned(id, companyId, false)); }

    public PageResponse<JobPostResponse> listOwn(UUID companyId, PostStatus status, JobSearchRequest filter) {
        Specification<JobPost> owned = (root, query, cb) -> cb.and(cb.equal(root.get("companyId"), companyId), cb.isFalse(root.get("isDeleted")));
        var now = clock.instant();
        var result = jobs.findAll(owned.and(JobSpecifications.status(status, now)).and(JobSpecifications.filters(filter)), pageable(filter));
        if (!result.isEmpty()) jobs.fetchDetailsByIds(result.map(JobPost::getJobPostId).getContent());
        return PageResponse.from(result.map(job -> JobPostResponse.from(job, now)));
    }
    @Transactional
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public JobPostResponse update(UUID id, CompanyClient.Company company, JobPostUpdateRequest request) {
        var job = owned(id, company.id(), false);
        version(job, request.getVersion());
        boolean expired = effectiveStatus(job) == PostStatus.EXPIRED;
        requireEditable(job);
        if (expired && (request.getDeadline() == null || !request.getDeadline().isAfter(clock.instant())))
            throw invalid("deadline", "A future deadline is required to edit an expired job");
        apply(job, request);
        // Extending an expired posting saves it as paused; the recruiter must explicitly resume it.
        if (expired) job.setStatus(PostStatus.PAUSED);
        if (job.getStatus() == PostStatus.ACTIVE) {
            requireVerified(company);
            validatePublish(job);
            visibility.record(company);
        }
        return response(jobs.saveAndFlush(job));
    }
    @Transactional
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public JobPostResponse command(UUID id, CompanyClient.Company company, String command, JobCommandRequest request) {
        var job = owned(id, company.id(), false);
        version(job, request.version());
        var status = effectiveStatus(job);
        var now = clock.instant();
        switch (command) {
            case "publish" -> {
                requireStatus(status, PostStatus.DRAFT);
                requireVerified(company);
                validatePublish(job);
                job.setStatus(PostStatus.ACTIVE);
                job.setPublishedAt(now);
                visibility.record(company);
            }
            case "resume" -> {
                requireStatus(status, PostStatus.PAUSED);
                requireVerified(company);
                validatePublish(job);
                job.setStatus(PostStatus.ACTIVE);
                visibility.record(company);
            }
            case "pause" -> { requireStatus(status, PostStatus.ACTIVE); job.setStatus(PostStatus.PAUSED); }
            case "close" -> {
                if (status != PostStatus.ACTIVE && status != PostStatus.PAUSED) throw transition();
                job.setStatus(PostStatus.CLOSED);
                job.setClosedAt(now);
                job.setCloseReason(request.reason() == null || request.reason().isBlank() ? "closed_by_recruiter" : request.reason().strip());
            }
            default -> throw transition();
        }
        return response(jobs.saveAndFlush(job));
    }
    @Transactional
    @CacheEvict(cacheNames = "jobSearch", allEntries = true)
    public void delete(UUID id, UUID companyId, long expectedVersion) {
        var job = owned(id, companyId, true);
        if (job.isDeleted()) return;
        version(job, expectedVersion);
        job.setDeleted(true);
        job.setDeletedAt(clock.instant());
        jobs.flush();
    }
    @Cacheable(
        cacheNames = "jobSearch",
        key = "{#filter.keyword,#filter.categoryId,#filter.location,#filter.provinceId,#filter.wardId,#filter.salaryMin,#filter.salaryMax,#filter.salaryCurrency,#filter.isSalaryNegotiable,#filter.experienceLevel,#filter.jobType,#filter.workMode,#filter.companyId,#filter.page,#filter.size,#filter.sort}"
    )
    public PageResponse<JobSummaryResponse> search(JobSearchRequest filter) {
        var result = jobs.findAll(JobSpecifications.visible(clock.instant()).and(JobSpecifications.filters(filter)), pageable(filter));
        return PageResponse.from(result.map(JobSummaryResponse::from));
    }
    public PublicJobResponse getPublic(UUID id) {
        var job = visible(id, clock.instant());
        jobs.fetchDetailsByIds(List.of(id));
        return PublicJobResponse.from(job);
    }
    public JobPost visible(UUID id, Instant now) {
        Specification<JobPost> byId = (root, query, cb) -> cb.equal(root.get("jobPostId"), id);
        return jobs.findOne(JobSpecifications.visible(now).and(byId)).orElseThrow(JobPostService::notFound);
    }
    public static Pageable pageable(JobSearchRequest filter) {
        String[] parts = filter.getSort().split(",");
        return PageRequest.of(filter.getPage(), filter.getSize(), Sort.by(Sort.Direction.fromString(parts[1]), parts[0]).and(Sort.by("jobPostId")));
    }
    private void apply(JobPost job, JobPostCreationRequest request) {
        var selectedCategory = request.getCategoryId() == null ? null : categories.findById(request.getCategoryId())
                .orElseThrow(() -> invalid("categoryId", "Category does not exist"));
        boolean keepingCategory = job.getCategory() != null
                && job.getCategory().getCategoryId().equals(request.getCategoryId());
        if (selectedCategory != null && !selectedCategory.isActive() && !keepingCategory) {
            throw invalid("categoryId", "Category is disabled and cannot be selected");
        }
        job.setCategory(selectedCategory);
        var ids = request.getSkillIds();
        var selected = skills.findAllById(ids);
        if (selected.size() != ids.size()) throw invalid("skillIds", "Skill IDs are missing or duplicated");
        // Retain composite-key entities to avoid deleting and reinserting the same key in one flush.
        Set<Long> desired = new HashSet<>(ids);
        job.getSkills().removeIf(link -> !desired.contains(link.getSkill().getSkillId()));
        Set<Long> retained = new HashSet<>();
        job.getSkills().forEach(link -> retained.add(link.getSkill().getSkillId()));
        selected.stream().filter(skill -> !retained.contains(skill.getSkillId())).forEach(job::addSkill);
        job.setTitle(request.getTitle()); job.setDescription(request.getDescription());
        job.setRequirements(request.getRequirements()); job.setBenefits(request.getBenefits());
        job.setSalaryMin(request.getSalaryMin()); job.setSalaryMax(request.getSalaryMax());
        job.setSalaryCurrency(request.getSalaryCurrency()); job.setIsSalaryNegotiable(request.getIsSalaryNegotiable());
        if (request.getLocations() != null) {
            var resolved = jobLocations.resolve(request.getLocations());
            job.getLocations().clear();
            job.getLocations().addAll(resolved.locations());
            // Preserve the legacy display field; structured data is authoritative when supplied.
            job.setLocation(resolved.locations().isEmpty() ? request.getLocation() : resolved.label());
        } else if (job.getLocations().isEmpty()) {
            job.setLocation(request.getLocation());
        }
        job.setExperienceLevel(request.getExperienceLevel());
        job.setJobType(request.getJobType()); job.setWorkMode(request.getWorkMode());
        job.setHeadCount(request.getHeadCount()); job.setDeadline(request.getDeadline());
        // Collection-only edits must also dirty the parent so @Version detects races.
        job.setUpdatedAt(clock.instant());
    }
    private void validatePublish(JobPost job) {
        if (job.getTitle() == null || job.getTitle().isBlank()) throw invalid("title", "Title is required to publish");
        if (job.getDescription() == null || job.getDescription().isBlank()) throw invalid("description", "Description is required to publish");
        if (job.getRequirements() == null || job.getRequirements().isBlank()) throw invalid("requirements", "Requirements are required to publish");
        if (job.getCategory() == null) throw invalid("categoryId", "Category is required to publish");
        if (job.getLocation() == null || job.getLocation().isBlank()) throw invalid("location", "Location is required to publish");
        if (job.getJobType() == null) throw invalid("jobType", "Job type is required to publish");
        if (job.getWorkMode() == null) throw invalid("workMode", "Work mode is required to publish");
        if (job.getExperienceLevel() == null) throw invalid("experienceLevel", "Experience level is required to publish");
        if (job.getHeadCount() == null || job.getHeadCount() <= 0) throw invalid("headCount", "Positive headcount is required to publish");
        if (job.getDeadline() == null || !job.getDeadline().isAfter(clock.instant())) throw invalid("deadline", "Future deadline is required to publish");
        if (!Boolean.TRUE.equals(job.getIsSalaryNegotiable()) && (job.getSalaryMin() == null || job.getSalaryMax() == null))
            throw invalid("salaryMin", "A complete salary range or negotiable salary is required to publish");
    }
    private JobPost owned(UUID id, UUID companyId, boolean includeDeleted) {
        var job = jobs.findByJobPostIdAndCompanyId(id, companyId).orElseThrow(JobPostService::notFound);
        if (job.isDeleted() && !includeDeleted) throw notFound();
        return job;
    }
    private PostStatus effectiveStatus(JobPost job) {
        return JobEligibilityPolicy.effectiveStatus(job, clock.instant());
    }
    private void requireEditable(JobPost job) {
        if (effectiveStatus(job) == PostStatus.CLOSED) throw transition();
    }
    private static void version(JobPost job, Long expected) {
        if (!Objects.equals(job.getVersion(), expected)) throw new JobException(HttpStatus.CONFLICT, "STALE_VERSION", "Job changed; reload before retrying");
    }
    private static void requireVerified(CompanyClient.Company company) {
        if (!"VERIFIED".equals(company.verificationStatus())) throw new JobException(HttpStatus.FORBIDDEN, "COMPANY_NOT_VERIFIED", "Verified company is required");
    }
    private static void requireStatus(PostStatus actual, PostStatus required) { if (actual != required) throw transition(); }
    private JobPostResponse response(JobPost job) { return JobPostResponse.from(job, clock.instant()); }
    public static JobException invalid(String field, String message) { return new JobException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message, field); }
    private static JobException transition() { return new JobException(HttpStatus.CONFLICT, "INVALID_JOB_TRANSITION", "Job status does not allow this action"); }
    public static JobException notFound() { return new JobException(HttpStatus.NOT_FOUND, "JOB_NOT_FOUND", "Job not found"); }
}
