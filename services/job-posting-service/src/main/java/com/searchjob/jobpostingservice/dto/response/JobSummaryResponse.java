package com.searchjob.jobpostingservice.dto.response;

import com.searchjob.jobpostingservice.entity.*;
import java.time.Instant;
import java.util.UUID;

public record JobSummaryResponse(UUID jobPostId, UUID companyId, Long categoryId, String title,
        String location, java.util.List<JobLocationResponse> locations, Long salaryMin, Long salaryMax, Long salaryMinVnd, Long salaryMaxVnd, String salaryCurrency, Boolean isSalaryNegotiable,
        ExperienceLevel experienceLevel, JobType jobType, WorkMode workMode, Instant deadline, Instant publishedAt) {
    public static JobSummaryResponse from(JobPost job) {
        return new JobSummaryResponse(job.getJobPostId(), job.getCompanyId(), job.getCategory().getCategoryId(),
                job.getTitle(), job.getLocation(), JobLocationResponse.from(job), job.getSalaryMin(), job.getSalaryMax(), job.getSalaryMinVnd(), job.getSalaryMaxVnd(), job.getSalaryCurrency(),
                job.getIsSalaryNegotiable(), job.getExperienceLevel(), job.getJobType(), job.getWorkMode(), job.getDeadline(), job.getPublishedAt());
    }
}
