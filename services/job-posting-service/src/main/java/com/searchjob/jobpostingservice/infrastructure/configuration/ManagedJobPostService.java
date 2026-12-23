package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.command.*;
import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.port.CompanyVisibilityPort;
import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.application.service.JobLocationService;
import com.searchjob.jobpostingservice.application.service.JobPostService;
import com.searchjob.jobpostingservice.domain.model.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Spring transaction/cache boundary around the framework-independent application service. */
@Service
@Transactional(readOnly = true)
public class ManagedJobPostService extends JobPostService {
  public ManagedJobPostService(
      JobCommandStore jobs,
      JobCategoryRepository categories,
      SkillRepository skills,
      CompanyVisibilityPort visibility,
      UserVisibilityPort userVisibility,
      JobPostingQuotaPort postingQuota,
      Clock clock,
      JobLocationService jobLocations) {
    super(jobs, categories, skills, visibility, userVisibility, postingQuota, clock, jobLocations);
  }

  @Override
  @Transactional
  @org.springframework.cache.annotation.CacheEvict(cacheNames = "jobSearch", allEntries = true)
  public JobPostResponse createDraft(
      UUID userId, CompanyPort.Company company, JobPostCreationRequest request) {
    return super.createDraft(userId, company, request);
  }

  @Override
  @Transactional
  @org.springframework.cache.annotation.CacheEvict(cacheNames = "jobSearch", allEntries = true)
  public JobPostResponse update(
      UUID id, CompanyPort.Company company, JobPostUpdateRequest request) {
    return super.update(id, company, request);
  }

  @Override
  @Transactional
  @org.springframework.cache.annotation.CacheEvict(cacheNames = "jobSearch", allEntries = true)
  public JobPostResponse command(
      UUID id, CompanyPort.Company company, String command, JobCommandRequest request) {
    return super.command(id, company, command, request);
  }

  @Override
  @Transactional
  @org.springframework.cache.annotation.CacheEvict(cacheNames = "jobSearch", allEntries = true)
  public JobPostResponse command(
      UUID userId,
      UUID id,
      CompanyPort.Company company,
      String command,
      JobCommandRequest request) {
    return super.command(userId, id, company, command, request);
  }

  @Override
  @Transactional
  @org.springframework.cache.annotation.CacheEvict(cacheNames = "jobSearch", allEntries = true)
  public void delete(UUID id, UUID companyId, long expectedVersion) {
    super.delete(id, companyId, expectedVersion);
  }
}
