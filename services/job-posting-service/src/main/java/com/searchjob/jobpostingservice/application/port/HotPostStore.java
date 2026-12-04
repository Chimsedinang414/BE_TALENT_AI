package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.application.result.HotPostOperation;
import java.time.Instant;
import java.util.UUID;

public interface HotPostStore {
  HotPostOperation request(UUID companyId, UUID jobId, UUID key, Instant deadline);

  HotPostOperation latest(UUID companyId, UUID jobId);
}
