package com.searchjob.subscription.domain.model;

import java.time.Instant;
import java.util.UUID;

public record SubscriptionExpired(
        UUID eventId,
        Instant timestamp,
        UUID subscriptionId,
        UUID userId,
        String planName,
        Instant expiresAt
) {}
