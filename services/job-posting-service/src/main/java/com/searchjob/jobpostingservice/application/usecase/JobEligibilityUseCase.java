package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.result.JobStatusResult;
import java.util.UUID;

/** Authoritative precondition for a submit command, not a public search query. */
public interface JobEligibilityUseCase {
  JobStatusResult status(UUID id);
}
