package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.result.JobSnapshotResult;
import com.searchjob.jobpostingservice.application.result.JobStatusResult;
import java.util.UUID;

public interface JobQueryUseCase {
    JobStatusResult status(UUID id);
    JobSnapshotResult snapshot(UUID id);
}
