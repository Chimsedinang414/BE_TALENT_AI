package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.result.HotPostOperation;
import com.searchjob.jobpostingservice.application.service.HotPostApplicationService;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ManagedHotPostService extends HotPostApplicationService {
  public ManagedHotPostService(
      JobCommandStore jobs,
      HotPostStore store,
      CompanyVisibilityPort companies,
      UserVisibilityPort users,
      Clock clock) {
    super(jobs, store, companies, users, clock);
  }

  @Override
  @Transactional
  public HotPostOperation request(UUID user, CompanyPort.Company company, UUID jobId, UUID key) {
    return super.request(user, company, jobId, key);
  }

  @Override
  @Transactional(readOnly = true)
  public HotPostOperation status(CompanyPort.Company company, UUID jobId) {
    return super.status(company, jobId);
  }
}
