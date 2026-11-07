package com.searchjob.jobpostingservice.dto.response;

import com.searchjob.jobpostingservice.entity.*;
import com.searchjob.jobpostingservice.service.JobEligibilityPolicy;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record JobPostResponse(UUID jobPostId, UUID companyId, Long categoryId, String title,
        String description, String requirements, String benefits, List<Long> skillIds,
        Long salaryMin, Long salaryMax, Long salaryMinVnd, Long salaryMaxVnd, String salaryCurrency, Boolean isSalaryNegotiable,
        String location, List<JobLocationResponse> locations, ExperienceLevel experienceLevel, JobType jobType, WorkMode workMode,
        Integer headCount, Instant deadline, PostStatus status, Instant createdAt, Instant updatedAt, Long version,
        Instant publishedAt, Instant closedAt, String closeReason) {
    public static JobPostResponse from(JobPost job) {
        return from(job, Instant.now());
    }
    public static JobPostResponse from(JobPost job, Instant now) {
        PostStatus status = JobEligibilityPolicy.effectiveStatus(job, now);
        return new JobPostResponse(job.getJobPostId(), job.getCompanyId(),
                job.getCategory() == null ? null : job.getCategory().getCategoryId(), job.getTitle(),
                job.getDescription(), job.getRequirements(), job.getBenefits(),
                job.getSkills().stream().map(s -> s.getSkill().getSkillId()).sorted().toList(),
                job.getSalaryMin(), job.getSalaryMax(), job.getSalaryMinVnd(), job.getSalaryMaxVnd(), job.getSalaryCurrency(), job.getIsSalaryNegotiable(),
                job.getLocation(), JobLocationResponse.from(job), job.getExperienceLevel(), job.getJobType(), job.getWorkMode(), job.getHeadCount(),
                job.getDeadline(), status, job.getCreatedAt(), job.getUpdatedAt(), job.getVersion(),
                job.getPublishedAt(), job.getClosedAt(), job.getCloseReason());
    }
}
