package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.domain.model.JobModerationLog;
import java.util.UUID;

public interface JobModerationLogStore {

    JobModerationLog save(JobModerationLog log);

    java.util.Optional<JobModerationLog> findByReportId(UUID reportId);

    PageResponse<JobModerationLog> findByJobPostId(UUID jobPostId, int page, int size);
}
