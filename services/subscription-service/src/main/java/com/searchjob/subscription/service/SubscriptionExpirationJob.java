package com.searchjob.subscription.service;

import com.searchjob.subscription.entity.Subscription;
import com.searchjob.subscription.entity.SubscriptionStatus;
import com.searchjob.subscription.repository.SubscriptionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@ConditionalOnProperty(name = "subscription.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SubscriptionExpirationJob {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionExpirationJob.class);

    private final SubscriptionRepository subscriptionRepository;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public SubscriptionExpirationJob(SubscriptionRepository subscriptionRepository,
                                     JdbcTemplate jdbc,
                                     ObjectMapper objectMapper) {
        this.subscriptionRepository = subscriptionRepository;
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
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
            try {
                String event = objectMapper.writeValueAsString(Map.of(
                        "event_id", UUID.randomUUID().toString(),
                        "event_type", "subscription.expired",
                        "event_version", "1.0",
                        "timestamp", now.toString(),
                        "source_service", "subscription-service",
                        "correlation_id", UUID.randomUUID().toString(),
                        "payload", Map.of(
                                "subscription_id", sub.getId().toString(),
                                "user_id", sub.getUserId().toString(),
                                "plan_name", sub.getPlan().getName(),
                                "expires_at", sub.getExpiresAt().toString())));
                jdbc.update("INSERT INTO subscription.outbox(aggregate_id, event_type, payload) VALUES (?, ?, CAST(? AS jsonb))",
                        sub.getId().toString(), "subscription.expired", event);
            } catch (Exception e) {
                log.error("Failed to save subscription expiration event for subscription {}", sub.getId(), e);
                throw new IllegalStateException("Could not save subscription.expired event", e);
            }
        }
    }
}

