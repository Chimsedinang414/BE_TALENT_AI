package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.JobPost;
import java.time.Instant;

/** Serializes a detached, immutable copy of the public posting content. */
public interface JobEvidenceEncoder {
    String encode(JobPost job, Instant capturedAt);
}
