package com.searchjob.jobpostingservice.service;

import com.searchjob.jobpostingservice.dto.response.*;
import com.searchjob.jobpostingservice.repository.*;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class SavedJobService {
    private final SavedJobRepository saved;
    private final JobPostService jobs;
    private final Clock clock;
    public record SavedResult(UUID jobPostId, boolean saved) {}
    public record SavedItem(JobSummaryResponse job, Instant savedAt) {}
    public SavedJobService(SavedJobRepository saved, JobPostService jobs, Clock clock) {
        this.saved = saved; this.jobs = jobs; this.clock = clock;
    }
    @Transactional
    public SavedResult save(UUID userId, UUID jobId) {
        var now = clock.instant();
        jobs.visible(jobId, now);
        saved.saveIfAbsent(UUID.randomUUID(), userId, jobId, now);
        return new SavedResult(jobId, true);
    }
    @Transactional
    public void remove(UUID userId, UUID jobId) { saved.remove(userId, jobId); }
    public PageResponse<SavedItem> list(UUID userId, int page, int size) {
        var now = clock.instant();
        var result = saved.findAll((root, query, cb) -> cb.and(cb.equal(root.get("userId"), userId),
                JobSpecifications.visible(root.join("jobPost"), query, cb, now)),
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"))));
        return PageResponse.from(result.map(item -> new SavedItem(JobSummaryResponse.from(item.getJobPost()), item.getCreatedAt())));
    }
}
