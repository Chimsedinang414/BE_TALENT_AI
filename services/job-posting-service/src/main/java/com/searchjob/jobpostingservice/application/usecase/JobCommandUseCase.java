package com.searchjob.jobpostingservice.application.usecase;

import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.application.service.JobPostService.*;
import com.searchjob.jobpostingservice.domain.model.*;
import java.time.*;
import java.util.*;

public interface JobCommandUseCase {
  JobPostResponse createDraft(
      UUID userId, CompanyPort.Company company, JobPostCreationRequest request);

  JobPostResponse update(UUID id, CompanyPort.Company company, JobPostUpdateRequest request);

  JobPostResponse command(
      UUID id, CompanyPort.Company company, String command, JobCommandRequest request);

  default JobPostResponse command(
      UUID userId,
      UUID id,
      CompanyPort.Company company,
      String command,
      JobCommandRequest request) {
    return command(id, company, command, request);
  }

  void delete(UUID id, UUID companyId, long expectedVersion);
}
