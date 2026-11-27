package com.searchjob.jobpostingservice.infrastructure.configuration;

import com.searchjob.jobpostingservice.application.service.JobPostService;

import com.searchjob.jobpostingservice.application.result.*;
import com.searchjob.jobpostingservice.application.port.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.UUID;
import com.searchjob.jobpostingservice.application.service.SavedJobService;

/** Spring transaction/cache boundary around the framework-independent application service. */
@Service
@Transactional(readOnly = true)
public class ManagedSavedJobService extends SavedJobService {
    public ManagedSavedJobService(SavedJobRepository saved, JobPostService jobs, Clock clock) { super(saved, jobs, clock); }

    @Override
    @Transactional
    public SavedResult save(UUID userId, UUID jobId) { return super.save(userId, jobId); }

    @Override
    @Transactional
    public void remove(UUID userId, UUID jobId) { super.remove(userId, jobId); }

    @Override
    public PageResponse<SavedItem> list(UUID userId, int page, int size) { return super.list(userId, page, size); }
}
