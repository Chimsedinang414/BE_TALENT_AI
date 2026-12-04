package com.searchjob.jobpostingservice.application.result;

import java.time.Instant;
import java.util.UUID;

public record HotPostOperation(
    UUID requestId, UUID jobId, String status, String errorCode, UUID grantId, Instant hotUntil) {}
