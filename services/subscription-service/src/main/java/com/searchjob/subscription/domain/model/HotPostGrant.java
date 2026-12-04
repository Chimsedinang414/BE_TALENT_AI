package com.searchjob.subscription.domain.model;

import java.time.Instant;
import java.util.UUID;

public record HotPostGrant(
    UUID id,
    UUID companyId,
    UUID periodId,
    UUID subscriptionId,
    UUID jobId,
    Instant expiresAt,
    String status) {}
