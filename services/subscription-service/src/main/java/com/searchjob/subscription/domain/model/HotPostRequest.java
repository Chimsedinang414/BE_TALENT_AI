package com.searchjob.subscription.domain.model;

import java.time.Instant;
import java.util.UUID;

public record HotPostRequest(UUID requestId, UUID companyId, UUID jobId, Instant deadline) {}
