package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.result.JobSnapshotResult;
import java.util.UUID;

public interface JobQueryUseCase {
  JobSnapshotResult snapshot(UUID id);
}
