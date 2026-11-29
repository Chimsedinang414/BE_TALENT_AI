package com.searchjob.jobpostingservice.application.result;

import com.searchjob.jobpostingservice.domain.model.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PublicJobResponse(UUID jobPostId, UUID companyId, Long categoryId, String title,
        String description, String requirements, String benefits, List<SkillResponse> skills,
        Long salaryMin, Long salaryMax, String salaryCurrency, Boolean isSalaryNegotiable,
        String location, List<JobLocationResponse> locations, ExperienceLevel experienceLevel, JobType jobType, WorkMode workMode,
        Integer headCount, Instant deadline, Instant publishedAt, Long version) {
    public record SkillResponse(Long skillId, String skillName) {}
    public static PublicJobResponse from(JobPost job) {
        return new PublicJobResponse(job.getJobPostId(), job.getCompanyId(), job.getCategory().getCategoryId(),
                job.getTitle(), job.getDescription(), job.getRequirements(), job.getBenefits(),
                job.getSkills().stream().map(s -> new SkillResponse(s.getSkill().getSkillId(), s.getSkill().getSkillName()))
                        .sorted(java.util.Comparator.comparing(SkillResponse::skillId)).toList(),
                job.getSalaryMin(), job.getSalaryMax(), job.getSalaryCurrency(), job.getIsSalaryNegotiable(),
                job.getLocation(), JobLocationResponse.from(job), job.getExperienceLevel(), job.getJobType(), job.getWorkMode(), job.getHeadCount(),
                job.getDeadline(), job.getPublishedAt(), job.getVersion());
    }
}
