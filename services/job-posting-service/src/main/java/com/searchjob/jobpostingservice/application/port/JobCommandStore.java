package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.domain.model.*;
import java.time.Instant;
import java.util.*;

public interface JobCommandStore {
  boolean existsByCategory_CategoryId(Long id);

  Optional<JobPost> findById(UUID id);

  Optional<JobPost> findByJobPostIdAndCompanyId(UUID id, UUID companyId);

  Optional<JobPost> findVisible(UUID id, Instant now);

  boolean isVisible(UUID id, Instant now);

  JobPost saveAndFlush(JobPost job);
}
