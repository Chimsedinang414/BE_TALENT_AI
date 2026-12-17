package com.searchjob.chat.domain.model;

/** Verified source of a message. Ordinary conversation messages can be job-neutral. */
public record JobContext(String applicationId, String jobId, String jobTitle) {
    public JobContext {
        jobTitle = jobTitle == null ? "" : jobTitle;
        if (applicationId == null || applicationId.isBlank() || jobId == null || jobId.isBlank()) {
            throw new IllegalArgumentException("Missing application or job");
        }
    }
}
