package com.searchjob.jobpostingservice.service;

import com.searchjob.jobpostingservice.entity.JobPost;
import com.searchjob.jobpostingservice.entity.PostStatus;
import java.time.Instant;

/** Shared effective lifecycle state for REST and gRPC, independent of scheduler timing. */
public final class JobEligibilityPolicy {
    private JobEligibilityPolicy() {}
    public static PostStatus effectiveStatus(JobPost job, Instant now) {
        if ((job.getStatus() == PostStatus.ACTIVE || job.getStatus() == PostStatus.PAUSED)
                && job.getDeadline() != null && !job.getDeadline().isAfter(now)) return PostStatus.EXPIRED;
        return job.getStatus();
    }
}
