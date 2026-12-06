package com.searchjob.jobpostingservice.application.result;

import com.searchjob.jobpostingservice.domain.model.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

public record JobSummaryResponse(UUID jobPostId, UUID companyId, Long categoryId, String title,
        String location, java.util.List<JobLocationResponse> locations, Long salaryMin, Long salaryMax, String salaryCurrency, Boolean isSalaryNegotiable,
        ExperienceLevel experienceLevel, JobType jobType, WorkMode workMode, Instant deadline, Instant publishedAt, Boolean isHot, Instant hotUntil) implements Serializable {
    public JobSummaryResponse {
        isHot = Boolean.TRUE.equals(isHot);
    }

    public JobSummaryResponse(UUID jobPostId, UUID companyId, Long categoryId, String title, String location, java.util.List<JobLocationResponse> locations, Long salaryMin, Long salaryMax, String salaryCurrency, Boolean isSalaryNegotiable, ExperienceLevel experienceLevel, JobType jobType, WorkMode workMode, Instant deadline, Instant publishedAt) {
        this(jobPostId, companyId, categoryId, title, location, locations, salaryMin, salaryMax, salaryCurrency, isSalaryNegotiable, experienceLevel, jobType, workMode, deadline, publishedAt,false,null);
    }
    public static JobSummaryResponse from(JobPost job) {
        return from(job, Instant.now());
    }
    public static JobSummaryResponse from(JobPost job, Instant now) {
        return new JobSummaryResponse(job.getJobPostId(), job.getCompanyId(), job.getCategory().getCategoryId(),
                job.getTitle(), job.getLocation(), JobLocationResponse.from(job), job.getSalaryMin(), job.getSalaryMax(), job.getSalaryCurrency(),
                job.getIsSalaryNegotiable(), job.getExperienceLevel(), job.getJobType(), job.getWorkMode(), job.getDeadline(), job.getPublishedAt(), job.effectiveHot(now), job.getHotUntil());
    }
    public JobSummaryResponse at(Instant now) {
        return new JobSummaryResponse(jobPostId, companyId, categoryId, title, location, locations, salaryMin, salaryMax, salaryCurrency, isSalaryNegotiable, experienceLevel, jobType, workMode, deadline, publishedAt, isHot && hotUntil != null && hotUntil.isAfter(now) && deadline != null && deadline.isAfter(now), hotUntil);
    }

}
