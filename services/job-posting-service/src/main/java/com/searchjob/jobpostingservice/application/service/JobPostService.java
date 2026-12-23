package com.searchjob.jobpostingservice.application.service;

import static com.searchjob.jobpostingservice.application.exception.JobException.FailureType.*;

import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.port.CompanyVisibilityPort;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.domain.policy.JobEligibilityPolicy;
import java.time.*;
import java.util.*;

public class JobPostService
    implements com.searchjob.jobpostingservice.application.usecase.JobCommandUseCase {
  private final JobCommandStore jobs;
  private final JobCategoryRepository categories;
  private final SkillRepository skills;
  private final CompanyVisibilityPort visibility;
  private final UserVisibilityPort userVisibility;
  private final JobPostingQuotaPort postingQuota;
  private final Clock clock;
  private final JobLocationService jobLocations;

  public JobPostService(
      JobCommandStore jobs,
      JobCategoryRepository categories,
      SkillRepository skills,
      CompanyVisibilityPort visibility,
      UserVisibilityPort userVisibility,
      JobPostingQuotaPort postingQuota,
      Clock clock,
      JobLocationService jobLocations) {
    this.jobs = jobs;
    this.categories = categories;
    this.skills = skills;
    this.visibility = visibility;
    this.userVisibility = userVisibility;
    this.postingQuota = postingQuota;
    this.clock = clock;
    this.jobLocations = jobLocations;
  }

  public JobPostResponse createDraft(
      UUID userId, CompanyPort.Company company, JobPostCreationRequest request) {
    requireUserNotLocked(userId);
    requireCompanyNotSuspended(company);
    JobPost job = new JobPost();
    job.setCompanyId(company.id());
    job.setCreatedBy(userId);
    apply(job, request);
    return response(jobs.saveAndFlush(job));
  }

  public JobPostResponse update(
      UUID id, CompanyPort.Company company, JobPostUpdateRequest request) {
    requireCompanyNotSuspended(company);
    var job = owned(id, company.id(), false);
    requireUserNotLocked(job.getCreatedBy());
    version(job, request.getVersion());
    boolean expired = effectiveStatus(job) == PostStatus.EXPIRED;
    requireEditable(job);
    if (expired
        && (request.getDeadline() == null || !request.getDeadline().isAfter(clock.instant())))
      throw invalid("deadline", "A future deadline is required to edit an expired job");
    apply(job, request);
    // Extending an expired posting saves it as paused; the recruiter must explicitly resume it.
    if (expired) job.setStatus(PostStatus.PAUSED);
    if (job.getStatus() == PostStatus.ACTIVE) {
      requireVerified(company);
      validatePublish(job);
      visibility.record(company, clock.instant());
    }
    return response(jobs.saveAndFlush(job));
  }

  public JobPostResponse command(
      UUID id, CompanyPort.Company company, String command, JobCommandRequest request) {
    return command(null, id, company, command, request);
  }

  @Override
  public JobPostResponse command(
      UUID userId,
      UUID id,
      CompanyPort.Company company,
      String command,
      JobCommandRequest request) {
    requireCompanyNotSuspended(company);
    var job = owned(id, company.id(), false);
    requireUserNotLocked(job.getCreatedBy());
    version(job, request.version());
    var status = effectiveStatus(job);
    var now = clock.instant();
    switch (command) {
      case "publish" -> {
        if (status != PostStatus.DRAFT && status != PostStatus.REJECTED
            && status != PostStatus.PENDING_REVIEW) throw transition();
        requireVerified(company);
        validatePublish(job);
        if (job.getPublishedAt() == null) {
          UUID quotaUserId = userId != null ? userId : job.getCreatedBy();
          if (quotaUserId == null) {
            throw new JobException(
                FORBIDDEN,
                "SUBSCRIPTION_ACCOUNT_REQUIRED",
                "A recruiter account is required to consume posting quota");
          }
          postingQuota.consumePost(quotaUserId, job.getJobPostId());
        }
        job.setStatus(PostStatus.ACTIVE);
        if (job.getPublishedAt() == null) job.setPublishedAt(now);
        job.setUpdatedAt(now);
        visibility.record(company, now);
      }
      case "resume" -> {
        requireStatus(status, PostStatus.PAUSED);
        requireVerified(company);
        validatePublish(job);
        job.setStatus(PostStatus.ACTIVE);
        visibility.record(company, clock.instant());
      }
      case "pause" -> {
        requireStatus(status, PostStatus.ACTIVE);
        job.setStatus(PostStatus.PAUSED);
      }
      case "close" -> {
        if (status != PostStatus.ACTIVE && status != PostStatus.PAUSED) throw transition();
        job.setStatus(PostStatus.CLOSED);
        job.setClosedAt(now);
        job.setCloseReason(
            request.reason() == null || request.reason().isBlank()
                ? "closed_by_recruiter"
                : request.reason().strip());
      }
      default -> throw transition();
    }
    return response(jobs.saveAndFlush(job));
  }

  public void delete(UUID id, UUID companyId, long expectedVersion) {
    var job = owned(id, companyId, true);
    requireUserNotLocked(job.getCreatedBy());
    if (job.isDeleted()) return;
    version(job, expectedVersion);
    job.setDeleted(true);
    job.setDeletedAt(clock.instant());
    jobs.saveAndFlush(job);
  }

  private void apply(JobPost job, JobPostCreationRequest request) {
    var selectedCategory =
        request.getCategoryId() == null
            ? null
            : categories
                .findById(request.getCategoryId())
                .orElseThrow(() -> invalid("categoryId", "Category does not exist"));
    boolean keepingCategory =
        job.getCategory() != null
            && job.getCategory().getCategoryId().equals(request.getCategoryId());
    if (selectedCategory != null && !selectedCategory.isActive() && !keepingCategory) {
      throw invalid("categoryId", "Category is disabled and cannot be selected");
    }
    job.setCategory(selectedCategory);
    var ids = request.getSkillIds();
    var selected = skills.findAllById(ids);
    if (selected.size() != ids.size())
      throw invalid("skillIds", "Skill IDs are missing or duplicated");
    // Retain composite-key entities to avoid deleting and reinserting the same key in one flush.
    Set<Long> desired = new HashSet<>(ids);
    job.getSkills().removeIf(link -> !desired.contains(link.getSkill().getSkillId()));
    Set<Long> retained = new HashSet<>();
    job.getSkills().forEach(link -> retained.add(link.getSkill().getSkillId()));
    selected.stream()
        .filter(skill -> !retained.contains(skill.getSkillId()))
        .forEach(job::addSkill);
    job.setTitle(request.getTitle());
    job.setDescription(request.getDescription());
    job.setRequirements(request.getRequirements());
    job.setBenefits(request.getBenefits());
    job.setSalaryMin(request.getSalaryMin());
    job.setSalaryMax(request.getSalaryMax());
    job.setSalaryCurrency(request.getSalaryCurrency());
    job.setIsSalaryNegotiable(request.getIsSalaryNegotiable());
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
    job.setJobType(request.getJobType());
    job.setWorkMode(request.getWorkMode());
    job.setHeadCount(request.getHeadCount());
    job.setDeadline(request.getDeadline());
    // Collection-only edits must also dirty the parent so @Version detects races.
    job.setUpdatedAt(clock.instant());
  }

  private void validatePublish(JobPost job) {
    if (job.getTitle() == null || job.getTitle().isBlank())
      throw invalid("title", "Title is required to publish");
    if (job.getDescription() == null || job.getDescription().isBlank())
      throw invalid("description", "Description is required to publish");
    if (job.getRequirements() == null || job.getRequirements().isBlank())
      throw invalid("requirements", "Requirements are required to publish");
    if (job.getCategory() == null) throw invalid("categoryId", "Category is required to publish");
    if (job.getLocation() == null || job.getLocation().isBlank())
      throw invalid("location", "Location is required to publish");
    if (job.getJobType() == null) throw invalid("jobType", "Job type is required to publish");
    if (job.getWorkMode() == null) throw invalid("workMode", "Work mode is required to publish");
    if (job.getExperienceLevel() == null)
      throw invalid("experienceLevel", "Experience level is required to publish");
    if (job.getHeadCount() == null || job.getHeadCount() <= 0)
      throw invalid("headCount", "Positive headcount is required to publish");
    if (job.getDeadline() == null || !job.getDeadline().isAfter(clock.instant()))
      throw invalid("deadline", "Future deadline is required to publish");
    if (!Boolean.TRUE.equals(job.getIsSalaryNegotiable())
        && (job.getSalaryMin() == null || job.getSalaryMax() == null))
      throw invalid(
          "salaryMin", "A complete salary range or negotiable salary is required to publish");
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
    PostStatus status = effectiveStatus(job);
    if (status == PostStatus.CLOSED || status == PostStatus.HIDDEN) throw transition();
  }

  private static void version(JobPost job, Long expected) {
    if (!Objects.equals(job.getVersion(), expected))
      throw new JobException(CONFLICT, "STALE_VERSION", "Job changed; reload before retrying");
  }

  private void requireUserNotLocked(UUID userId) {
    if (userId != null && userVisibility.isLocked(userId)) {
      throw new JobException(FORBIDDEN, "ACCOUNT_LOCKED", "Account is locked");
    }
  }

  private static void requireCompanyNotSuspended(CompanyPort.Company company) {
    if (company != null && "SUSPENDED".equals(company.status())) {
      throw new JobException(FORBIDDEN, "COMPANY_SUSPENDED", "Company is currently suspended");
    }
  }

  private static void requireVerified(CompanyPort.Company company) {
    requireCompanyNotSuspended(company);
    if (!"VERIFIED".equals(company.verificationStatus()))
      throw new JobException(FORBIDDEN, "COMPANY_NOT_VERIFIED", "Verified company is required");
  }

  private static void requireStatus(PostStatus actual, PostStatus required) {
    if (actual != required) throw transition();
  }

  private JobPostResponse response(JobPost job) {
    return JobPostResponse.from(job, clock.instant());
  }

  public static JobException invalid(String field, String message) {
    return new JobException(INVALID_INPUT, "VALIDATION_FAILED", message, field);
  }

  private static JobException transition() {
    return new JobException(
        CONFLICT, "INVALID_JOB_TRANSITION", "Job status does not allow this action");
  }

  public static JobException notFound() {
    return new JobException(NOT_FOUND, "JOB_NOT_FOUND", "Job not found");
  }
}
