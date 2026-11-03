package com.searchjob.subscription.service;

import com.searchjob.subscription.entity.Subscription;
import com.searchjob.subscription.entity.SubscriptionStatus;
import com.searchjob.subscription.repository.SubscriptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@ConditionalOnProperty(name = "subscription.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SubscriptionExpirationJob {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionExpirationJob.class);

    private final SubscriptionRepository subscriptionRepository;

    public SubscriptionExpirationJob(SubscriptionRepository subscriptionRepository) {
        this.subscriptionRepository = subscriptionRepository;
    }

    @Scheduled(cron = "${subscription.scheduling.expiration-cron:0 0 * * * *}")
    @Transactional
    public void sweepExpiredSubscriptions() {
        Instant now = Instant.now();
        List<Subscription> expiredList = subscriptionRepository.findExpiredSubscriptions(SubscriptionStatus.ACTIVE, now);
        if (expiredList.isEmpty()) {
            return;
        }

        log.info("Found {} active subscriptions that have passed expiration date. Marking as EXPIRED.", expiredList.size());
        for (Subscription sub : expiredList) {
            sub.setStatus(SubscriptionStatus.EXPIRED);
            subscriptionRepository.save(sub);
            log.info("Subscription {} of user {} expired on {}", sub.getId(), sub.getUserId(), sub.getExpiresAt());
        }
    }
}

