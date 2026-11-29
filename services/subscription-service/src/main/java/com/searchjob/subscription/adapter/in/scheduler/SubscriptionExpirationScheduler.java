package com.searchjob.subscription.adapter.in.scheduler;

import com.searchjob.subscription.application.port.in.SubscriptionUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inbound scheduler adapter: periodically expires overdue subscriptions.
 */
public class SubscriptionExpirationScheduler {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionExpirationScheduler.class);

    private final SubscriptionUseCase subscriptionUseCase;

    public SubscriptionExpirationScheduler(SubscriptionUseCase subscriptionUseCase) {
        this.subscriptionUseCase = subscriptionUseCase;
    }

    /** Runs every hour, marking overdue subscriptions as EXPIRED and enqueueing lifecycle events. */
    @Scheduled(cron = "${subscription.expiration.cron:0 0 * * * *}")
    @Transactional
    public void expireOverdueSubscriptions() {
        log.info("Running subscription expiration job...");
        int count = subscriptionUseCase.expireOverdueSubscriptions();
        log.info("Subscription expiration job finished. Updated: {}", count);
    }
}
