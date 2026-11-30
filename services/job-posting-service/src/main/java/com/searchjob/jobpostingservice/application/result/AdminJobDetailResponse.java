package com.searchjob.jobpostingservice.application.result;

import com.searchjob.jobpostingservice.domain.model.ExperienceLevel;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.JobType;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import com.searchjob.jobpostingservice.domain.model.WorkMode;
import com.searchjob.jobpostingservice.domain.policy.JobEligibilityPolicy;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Full job posting representation for Admin inspection, including moderation and soft-delete evidence. */
public record AdminJobDetailResponse(
        UUID jobPostId,
        UUID companyId,
        Long categoryId,
        String categoryName,
        String title,
        String description,
        String requirements,
        String benefits,
        List<Long> skillIds,
        Long salaryMin,
        Long salaryMax,
        String salaryCurrency,
        Boolean isSalaryNegotiable,
        String location,
        List<JobLocationResponse> locations,
        ExperienceLevel experienceLevel,
        JobType jobType,
        WorkMode workMode,
        Integer headCount,
        Instant deadline,
        PostStatus status,
        Long viewCount,
        Long applicationCount,
        Instant publishedAt,
        UUID reviewedBy,
        Instant reviewedAt,
        String moderationNote,
        Instant hiddenAt,
        UUID hiddenBy,
        String hiddenReason,
        boolean isDeleted,
        Instant deletedAt,
        UUID deletedBy,
        String deleteReason,
        Instant closedAt,
        String closeReason,
        UUID createdBy,
        Instant createdAt,
        Instant updatedAt,
        Long version
) {
    public static AdminJobDetailResponse from(JobPost job, Instant now) {
        return new AdminJobDetailResponse(
                job.getJobPostId(),
                job.getCompanyId(),
                job.getCategory() == null ? null : job.getCategory().getCategoryId(),
                job.getCategory() == null ? null : job.getCategory().getCategoryName(),
                job.getTitle(),
                job.getDescription(),
                job.getRequirements(),
                job.getBenefits(),
                job.getSkills().stream().map(s -> s.getSkill().getSkillId()).sorted().toList(),
                job.getSalaryMin(),
                job.getSalaryMax(),
                job.getSalaryCurrency(),
                job.getIsSalaryNegotiable(),
                job.getLocation(),
                job.getLocations().stream().map(JobLocationResponse::from).toList(),
                job.getExperienceLevel(),
                job.getJobType(),
                job.getWorkMode(),
                job.getHeadCount(),
                job.getDeadline(),
                JobEligibilityPolicy.effectiveStatus(job, now),
                job.getViewCount(),
                job.getApplicationCount(),
                job.getPublishedAt(),
                job.getReviewedBy(),
                job.getReviewedAt(),
                job.getModerationNote(),
                job.getHiddenAt(),
                job.getHiddenBy(),
                job.getHiddenReason(),
                job.isDeleted(),
                job.getDeletedAt(),
                job.getDeletedBy(),
                job.getDeleteReason(),
                job.getClosedAt(),
                job.getCloseReason(),
                job.getCreatedBy(),
                job.getCreatedAt(),
                job.getUpdatedAt(),
                job.getVersion()
        );
    }
}
