package com.searchjob.chat.domain.model;

/** Snapshot of a public job from the sender's company, independent of the original application. */
public record AttachedJob(String jobId, String title) {}
