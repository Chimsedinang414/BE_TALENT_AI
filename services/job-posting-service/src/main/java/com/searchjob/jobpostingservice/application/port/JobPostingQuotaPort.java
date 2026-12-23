package com.searchjob.jobpostingservice.application.port;

import java.util.UUID;

public interface JobPostingQuotaPort {
  void consumePost(UUID userId, UUID jobId);
}
