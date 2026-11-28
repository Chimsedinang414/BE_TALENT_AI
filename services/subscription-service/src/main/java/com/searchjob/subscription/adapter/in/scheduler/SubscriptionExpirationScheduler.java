package com.searchjob.subscription.adapter.in.scheduler;

import com.searchjob.subscription.domain.port.in.SubscriptionUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Inbound scheduler adapter: periodically expires overdue subscriptions.
 * Replaces inline {@code @Scheduled} in legacy {@link com.searchjob.subscription.service.SubscriptionExpirationJob}.
 */
public class SubscriptionExpirationScheduler {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionExpirationScheduler.class);

    private final SubscriptionUseCase subscriptionUseCase;

    public SubscriptionExpirationScheduler(SubscriptionUseCase subscriptionUseCase) {
        this.subscriptionUseCase = subscriptionUseCase;
    }

    /** Runs every hour. Marks expired subscriptions as EXPIRED in bulk. */
    @Scheduled(cron = "${subscription.expiration.cron:0 0 * * * *}")
    public void expireOverdueSubscriptions() {
        log.info("Running subscription expiration job...");
        int count = subscriptionUseCase.expireOverdueSubscriptions();
        log.info("Subscription expiration job finished. Updated: {}", count);
    }
}
