package com.searchjob.jobpostingservice.application.result;

import java.util.List;
import java.util.UUID;

public record JobSnapshotResult(UUID jobId, String title, String description, String requirements, long version,
        UUID companyId, String companyName, String location, String employmentType, String experienceLevel,
        List<String> requiredSkills, String snapshotAt) {}
