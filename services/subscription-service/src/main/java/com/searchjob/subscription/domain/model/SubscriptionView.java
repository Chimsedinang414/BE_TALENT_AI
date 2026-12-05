package com.searchjob.subscription.domain.model;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Read-only domain view of a Subscription with quota information.
 * Used by application services to pass data to controllers without exposing JPA entities.
 *
 * @param id        subscription UUID
 * @param userId    owner user UUID
 * @param planCode  plan code (FREE, BASIC, PRO...)
 * @param planName  display name
 * @param status    lifecycle status
 * @param startedAt when the subscription started
 * @param expiresAt when the subscription expires
 * @param quotas    map of featureKey → QuotaDetail (limit, used, remaining)
 */
public record SubscriptionView(
        UUID id,
        UUID userId,
        String planCode,
        String planName,
        SubscriptionStatus status,
        Instant startedAt,
        Instant expiresAt,
        Map<String, QuotaDetail> quotas,
        UUID companyId,
        UUID periodId
) {
    public SubscriptionView(UUID id, UUID userId, String planCode, String planName, SubscriptionStatus status,
                            Instant startedAt, Instant expiresAt, Map<String, QuotaDetail> quotas) {
        this(id, userId, planCode, planName, status, startedAt, expiresAt, quotas, null, null);
    }
    /**
     * Per-feature quota breakdown.
     *
     * @param limit     raw limit value (int, "UNLIMITED", "true")
     * @param used      how many units consumed
     * @param remaining remaining (may be "UNLIMITED" or int)
     */
    public record QuotaDetail(Object limit, int used, Object remaining) {}
}
