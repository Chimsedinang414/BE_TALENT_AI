package com.searchjob.jobpostingservice.domain.policy;

import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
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
