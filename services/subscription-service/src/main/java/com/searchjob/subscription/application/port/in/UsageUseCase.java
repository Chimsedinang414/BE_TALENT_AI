package com.searchjob.subscription.application.port.in;

import com.searchjob.subscription.domain.model.UsageResult;

import java.util.UUID;

/**
 * Inbound port: internal quota consumption (called by job-posting-service via REST).
 */
public interface UsageUseCase {

    /**
     * Atomically checks and decrements the named feature quota for the user's active subscription.
     *
     * @param userId     the recruiter performing the action
     * @param featureKey the quota dimension (e.g. JOB_POSTING_LIMIT)
     * @param quantity   units to consume
     * @return remaining quota after consumption
     * @throws com.searchjob.subscription.domain.exception.QuotaExceededException if quota exhausted
     */
    UsageResult consumeUsage(UUID userId, String featureKey, int quantity);

    default UsageResult consumeUsage(
            UUID userId, String featureKey, int quantity, UUID referenceId) {
        return consumeUsage(userId, featureKey, quantity);
    }
}
