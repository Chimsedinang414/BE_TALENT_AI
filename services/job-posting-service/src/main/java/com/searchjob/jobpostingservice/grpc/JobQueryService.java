package com.searchjob.jobpostingservice.grpc;

import com.searchjob.job.grpc.JobServiceOuterClass.*;
import com.searchjob.jobpostingservice.client.CompanyClient;
import com.searchjob.jobpostingservice.entity.*;
import com.searchjob.jobpostingservice.repository.*;
import com.searchjob.jobpostingservice.service.JobEligibilityPolicy;
import io.grpc.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.*;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class JobQueryService {
    private final JobPostRepository jobs;
    private final CompanyClient companies;
    private final Clock clock;

    public JobQueryService(JobPostRepository jobs, CompanyClient companies, Clock clock) {
        this.jobs = jobs; this.companies = companies; this.clock = clock;
    }

    public GetJobStatusResponse status(UUID id) {
        var job = find(id);
        var now = clock.instant();
        // Exact REST visibility predicate; company verification has no TTL in the current domain.
        boolean accepting = jobs.exists(JobSpecifications.visible(now).and(
                (root, query, cb) -> cb.equal(root.get("jobPostId"), id)));
        return GetJobStatusResponse.newBuilder().setJobId(id.toString())
                .setStatus(JobEligibilityPolicy.effectiveStatus(job, now).name().toLowerCase(Locale.ROOT))
                .setIsAccepting(accepting).setCompanyId(job.getCompanyId().toString())
                .setExpiresAt(job.getDeadline() == null ? "" : job.getDeadline().toString()).build();
    }

    public GetJobSnapshotResponse snapshot(UUID id) {
        var job = find(id);
        if (job.getStatus() == PostStatus.DRAFT || job.getPublishedAt() == null)
            throw Status.FAILED_PRECONDITION.withDescription("Job has never been published").asRuntimeException();
        jobs.fetchDetailsByIds(List.of(id));
        // Company owns this information; never read its database from Job Posting.
        var company = companies.getPublic(job.getCompanyId());
        if (company.name() == null || company.name().isBlank())
            throw Status.UNAVAILABLE.withDescription("Company name is unavailable").asRuntimeException();
        return GetJobSnapshotResponse.newBuilder().setJobId(id.toString()).setTitle(text(job.getTitle()))
                .setDescription(text(job.getDescription())).setRequirements(text(job.getRequirements()))
                .setVersion(job.getVersion())
                .setCompanyId(job.getCompanyId().toString()).setCompanyName(company.name())
                .setLocation(text(job.getLocation())).setEmploymentType(enumText(job.getJobType()))
                .setExperienceLevel(enumText(job.getExperienceLevel()))
                .addAllRequiredSkills(job.getSkills().stream().map(link -> link.getSkill().getSkillName()).sorted().toList())
                .setSnapshotAt(clock.instant().toString()).build();
    }

    private JobPost find(UUID id) {
        return jobs.findById(id).filter(job -> !job.isDeleted())
                .orElseThrow(() -> Status.NOT_FOUND.withDescription("Job not found").asRuntimeException());
    }
    private static String text(String value) { return value == null ? "" : value; }
    private static String enumText(Enum<?> value) { return value == null ? "" : value.name().toLowerCase(Locale.ROOT); }
}
