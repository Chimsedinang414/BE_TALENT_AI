package com.searchjob.application.infrastructure.client;

import com.searchjob.application.usecase.gateway.JobGateway;
import org.springframework.stereotype.Component;
import java.util.UUID;

@Component
public class GrpcJobGateway implements JobGateway {
    private final JobClient client;
    public GrpcJobGateway(JobClient client) { this.client = client; }
    public JobStatus status(UUID job) {
        var result = client.status(job);
        return new JobStatus(result.getJobId(), result.getCompanyId(), result.getIsAccepting(), result.getRecruiterId());
    }
    public JobSnapshot snapshot(UUID job) {
        var result = client.snapshot(job);
        return new JobSnapshot(result.getJobId(), result.getCompanyId(), result.getTitle(), result.getCompanyName(),
                result.getLocation(), result.getEmploymentType(), result.getExperienceLevel(), result.getRequiredSkillsList(), result.getSnapshotAt());
    }
}
