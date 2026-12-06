package com.searchjob.jobpostingservice.application.result;

import com.searchjob.jobpostingservice.domain.model.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PublicJobResponse(UUID jobPostId, UUID companyId, Long categoryId, String title,
        String description, String requirements, String benefits, List<SkillResponse> skills,
        Long salaryMin, Long salaryMax, String salaryCurrency, Boolean isSalaryNegotiable,
        String location, List<JobLocationResponse> locations, ExperienceLevel experienceLevel, JobType jobType, WorkMode workMode,
        Integer headCount, Instant deadline, Instant publishedAt, Long version, Boolean isHot, Instant hotUntil) {
    public record SkillResponse(Long skillId, String skillName) {}
    public PublicJobResponse {
        isHot = Boolean.TRUE.equals(isHot);
    }

    public PublicJobResponse(UUID jobPostId, UUID companyId, Long categoryId, String title, String description, String requirements, String benefits, List<SkillResponse> skills, Long salaryMin, Long salaryMax, String salaryCurrency, Boolean isSalaryNegotiable, String location, List<JobLocationResponse> locations, ExperienceLevel experienceLevel, JobType jobType, WorkMode workMode, Integer headCount, Instant deadline, Instant publishedAt, Long version) {
        this(jobPostId, companyId, categoryId, title, description, requirements, benefits, skills, salaryMin, salaryMax, salaryCurrency, isSalaryNegotiable, location, locations, experienceLevel, jobType, workMode, headCount, deadline, publishedAt, version,false,null);
    }
    public static PublicJobResponse from(JobPost job) {
        return from(job, Instant.now());
    }
    public static PublicJobResponse from(JobPost job, Instant now) {
        return new PublicJobResponse(job.getJobPostId(), job.getCompanyId(), job.getCategory().getCategoryId(),
                job.getTitle(), job.getDescription(), job.getRequirements(), job.getBenefits(),
                job.getSkills().stream().map(s -> new SkillResponse(s.getSkill().getSkillId(), s.getSkill().getSkillName()))
                        .sorted(java.util.Comparator.comparing(SkillResponse::skillId)).toList(),
                job.getSalaryMin(), job.getSalaryMax(), job.getSalaryCurrency(), job.getIsSalaryNegotiable(),
                job.getLocation(), JobLocationResponse.from(job), job.getExperienceLevel(), job.getJobType(), job.getWorkMode(), job.getHeadCount(),
                job.getDeadline(), job.getPublishedAt(), job.getVersion(), job.effectiveHot(now), job.getHotUntil());
    }
    public PublicJobResponse at(Instant now) {
        return new PublicJobResponse(jobPostId, companyId, categoryId, title, description, requirements, benefits, skills, salaryMin, salaryMax, salaryCurrency, isSalaryNegotiable, location, locations, experienceLevel, jobType, workMode, headCount, deadline, publishedAt, version, isHot && hotUntil != null && hotUntil.isAfter(now) && deadline != null && deadline.isAfter(now), hotUntil);
    }

}
