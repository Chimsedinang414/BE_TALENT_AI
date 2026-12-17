package com.searchjob.application.usecase.gateway;

import java.util.List;
import java.util.UUID;

public interface JobGateway {
    record JobStatus(String jobId, String companyId, boolean accepting, String recruiterId) {
        public JobStatus(String jobId, String companyId, boolean accepting) {
            this(jobId, companyId, accepting, "");
        }
    }
    record JobSnapshot(String jobId, String companyId, String title, String companyName,
            String location, String employmentType, String experienceLevel, List<String> requiredSkills, String snapshotAt) {}
    JobStatus status(UUID jobId);
    JobSnapshot snapshot(UUID jobId);
}
