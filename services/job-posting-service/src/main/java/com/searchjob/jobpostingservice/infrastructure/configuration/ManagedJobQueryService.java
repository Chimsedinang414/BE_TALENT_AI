package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.service.JobQueryService;
import java.time.Clock;
import org.springframework.stereotype.Service;

@Service
public class ManagedJobQueryService extends JobQueryService {
  public ManagedJobQueryService(JobQueries readModels, CompanyPort companies, Clock clock) {
    super(readModels, companies, clock);
  }
}
