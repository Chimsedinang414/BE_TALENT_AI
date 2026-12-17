package com.searchjob.notification.adapter.in.scheduler;

import com.searchjob.notification.domain.port.in.EmailDeliveryUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Inbound adapter: background scheduled job for retrying failed or pending email delivery tasks.
 */
@ConditionalOnProperty(name = "notification.email.retry-worker-enabled", havingValue = "true", matchIfMissing = true)
public class EmailDeliveryScheduler {

    private static final Logger log = LoggerFactory.getLogger(EmailDeliveryScheduler.class);

    private final EmailDeliveryUseCase emailDeliveryUseCase;

    public EmailDeliveryScheduler(EmailDeliveryUseCase emailDeliveryUseCase) {
        this.emailDeliveryUseCase = emailDeliveryUseCase;
    }

    @Scheduled(fixedDelayString = "${notification.email.retry-worker-interval-ms:600000}",
               initialDelayString = "${notification.email.retry-worker-initial-delay-ms:60000}")
    public void retryPendingDeliveries() {
        int processed = emailDeliveryUseCase.retryPendingDeliveries();
        if (processed > 0) {
            log.info("[EmailDeliveryScheduler] Dispatched {} pending email deliveries for retry", processed);
        }
    }
}
