package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.port.JobCommandStore;
import com.searchjob.jobpostingservice.application.service.JobEligibilityService;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ManagedJobEligibilityService extends JobEligibilityService {
  public ManagedJobEligibilityService(JobCommandStore jobs, Clock clock) {
    super(jobs, clock);
  }

  @Override
  public com.searchjob.jobpostingservice.application.result.JobStatusResult status(
      java.util.UUID id) {
    return super.status(id);
  }
}
