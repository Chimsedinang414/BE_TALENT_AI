package com.searchjob.jobpostingservice.application.service;

import com.searchjob.jobpostingservice.application.port.*;
import com.searchjob.jobpostingservice.application.result.*;
import java.time.*;
import java.util.UUID;

public class SavedJobService
    implements com.searchjob.jobpostingservice.application.usecase.SavedJobUseCase {
  private final SavedJobRepository saved;
  private final JobCommandStore jobs;
  private final Clock clock;

  public record SavedResult(UUID jobPostId, boolean saved) {}

  public record SavedItem(JobSummaryResponse job, Instant savedAt) {}

  public SavedJobService(SavedJobRepository saved, JobCommandStore jobs, Clock clock) {
    this.saved = saved;
    this.jobs = jobs;
    this.clock = clock;
  }

  public SavedResult save(UUID userId, UUID jobId) {
    var now = clock.instant();
    jobs.findVisible(jobId, now).orElseThrow(JobPostService::notFound);
    saved.saveIfAbsent(UUID.randomUUID(), userId, jobId, now);
    return new SavedResult(jobId, true);
  }

  public void remove(UUID userId, UUID jobId) {
    saved.remove(userId, jobId);
  }

  public PageResponse<SavedItem> list(UUID userId, int page, int size) {
    var now = clock.instant();
    var result = saved.listVisible(userId, now, page, size);
    return result.map(
        item -> new SavedItem(JobSummaryResponse.from(item.getJobPost()), item.getCreatedAt()));
  }
}
