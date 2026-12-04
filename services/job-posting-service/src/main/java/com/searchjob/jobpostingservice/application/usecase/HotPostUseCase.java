package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.result.HotPostOperation;
import java.util.UUID;

public interface HotPostUseCase {
  HotPostOperation request(UUID userId, CompanyPort.Company company, UUID jobId, UUID key);

  HotPostOperation status(CompanyPort.Company company, UUID jobId);
}
