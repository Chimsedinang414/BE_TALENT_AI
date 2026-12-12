package com.searchjob.notification.application.service;

import com.searchjob.notification.channel.EmailChannelSender;
import com.searchjob.notification.domain.port.in.EmailDeliveryUseCase;
import com.searchjob.notification.domain.port.out.EmailDeliveryRepositoryPort;
import com.searchjob.notification.domain.port.out.EmailSenderPort;
import com.searchjob.notification.entity.EmailDelivery;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.service.EmailUnsubscribeTokenService;
import com.searchjob.notification.service.EmailBounceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.PageRequest;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * Pure application service for asynchronous email delivery and retries.
 * No Spring annotations — wired by composition root.
 */
public class EmailDeliveryApplicationService implements EmailDeliveryUseCase {

    private static final Logger log = LoggerFactory.getLogger(EmailDeliveryApplicationService.class);
    private static final int DEFAULT_MAX_RETRIES = 5;

    private final EmailDeliveryRepositoryPort repository;
    private final EmailSenderPort emailSender;
    private final Executor asyncExecutor;
    private final int maxRetries;
    private final int digestWindowMinutes;
    private final EmailUnsubscribeTokenService unsubscribeTokens;
    private final EmailBounceService bounceService;

    public EmailDeliveryApplicationService(
            EmailDeliveryRepositoryPort repository,
            EmailSenderPort emailSender,
            Executor asyncExecutor,
            int maxRetries) {
        this(repository, emailSender, asyncExecutor, maxRetries, 15, null, null);
    }

    public EmailDeliveryApplicationService(
            EmailDeliveryRepositoryPort repository,
            EmailSenderPort emailSender,
            Executor asyncExecutor,
            int maxRetries,
            int digestWindowMinutes,
            EmailUnsubscribeTokenService unsubscribeTokens,
            EmailBounceService bounceService) {
        this.repository = repository;
        this.emailSender = emailSender;
        this.asyncExecutor = asyncExecutor;
        this.maxRetries = Math.max(1, maxRetries);
        this.digestWindowMinutes = Math.max(1, digestWindowMinutes);
        this.unsubscribeTokens = unsubscribeTokens;
        this.bounceService = bounceService;
    }

    public EmailDeliveryApplicationService(
            EmailDeliveryRepositoryPort repository,
            EmailSenderPort emailSender) {
        this(repository, emailSender, null, DEFAULT_MAX_RETRIES);
    }

    @Override
    public EmailDelivery enqueueAndDispatch(Notification notification, String eventKey) {
        if (notification == null || notification.recipientEmail == null || notification.recipientEmail.isBlank()) {
            return null;
        }
        if (bounceService != null && bounceService.isSuppressed(notification.recipientEmail)) {
            log.info("[EmailDelivery] Suppressed bounced email address");
            return null;
        }

        String deliveryKey = buildEmailIdempotencyKey(eventKey, notification.recipientId, notification.recipientEmail);
        EmailDelivery delivery = new EmailDelivery();
        delivery.id = deliveryKey;
        delivery.notificationId = notification.id;
        delivery.recipientId = notification.recipientId;
        delivery.recipientEmail = notification.recipientEmail.trim();
        delivery.notificationType = notification.type;
        delivery.subject = notification.subject;
        delivery.htmlBody = EmailChannelSender.buildNotificationTemplate(
                notification,
                unsubscribeTokens == null ? null : unsubscribeTokens.createUrl(notification.recipientId));
        delivery.status = EmailDelivery.STATUS_PENDING;
        delivery.retryCount = 0;
        delivery.maxRetries = this.maxRetries;
        delivery.nextRetryAt = isUrgent(notification.type) ? Instant.now() : digestWindowEnd(Instant.now());
        delivery.createdAt = Instant.now();
        delivery.updatedAt = Instant.now();

        try {
            delivery = repository.insert(delivery);
        } catch (DuplicateKeyException ex) {
            log.info("[EmailDelivery] Duplicate email delivery skipped idempotently: key={}", deliveryKey);
            return repository.findById(deliveryKey).orElse(delivery);
        }

        // Persist first so a rejected task or process restart cannot lose an immediate email.
        if (shouldDispatchImmediately(notification.type) && asyncExecutor != null) {
            String id = delivery.id;
            try {
                asyncExecutor.execute(() -> processDelivery(id));
            } catch (java.util.concurrent.RejectedExecutionException ex) {
                log.warn("[EmailDelivery] Immediate task rejected; delivery {} remains pending for retry", id);
            }
        }
        return delivery;
    }

    @Override
    public void processDelivery(String deliveryId) {
        EmailDelivery delivery = repository.claimForSending(deliveryId);
        if (delivery == null) {
            return;
        }

        try {
            boolean sent = emailSender.sendEmailSync(delivery.recipientEmail, delivery.subject, delivery.htmlBody);
            if (sent) {
                delivery.status = EmailDelivery.STATUS_SENT;
                delivery.sentAt = Instant.now();
                delivery.lastError = null;
                delivery.updatedAt = Instant.now();
                repository.save(delivery);
                log.info("[EmailDelivery] Successfully delivered email {} to {}", delivery.id, delivery.recipientEmail);
            } else {
                handleDeliveryFailure(delivery, new IllegalStateException("Email sending was skipped or rejected"));
            }
        } catch (Exception ex) {
            log.warn("[EmailDelivery] Delivery attempt failed for {} (to={}): {}",
                    delivery.id, delivery.recipientEmail, ex.getMessage());
            handleDeliveryFailure(delivery, ex);
        }
    }

    @Override
    public int retryPendingDeliveries() {
        List<EmailDelivery> pending = repository.findByStatusAndNextRetryAtLessThanEqual(
                EmailDelivery.STATUS_PENDING, Instant.now(), PageRequest.of(0, 50));

        if (pending.isEmpty()) {
            return 0;
        }

        Map<String, List<EmailDelivery>> groups = new LinkedHashMap<>();
        for (EmailDelivery delivery : pending) {
            if (shouldDispatchImmediately(delivery.notificationType)) {
                processDelivery(delivery.id);
                continue;
            }
            String key = delivery.recipientId + ":" + delivery.recipientEmail.toLowerCase();
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(delivery);
        }
        groups.values().forEach(this::processDigest);
        return pending.size();
    }

    private void processDigest(List<EmailDelivery> batch) {
        List<EmailDelivery> claimed = batch.stream().map(item -> repository.claimForSending(item.id))
                .filter(Objects::nonNull).toList();
        if (claimed.isEmpty()) return;
        try {
            String subject = claimed.size() == 1 ? claimed.get(0).subject
                    : "TalentAI: " + claimed.size() + " cập nhật mới";
            String body = claimed.size() == 1 ? claimed.get(0).htmlBody : EmailChannelSender.buildDigestTemplate(claimed);
            boolean sent = emailSender.sendEmailSync(claimed.get(0).recipientEmail, subject, body);
            if (!sent) throw new IllegalStateException("Email sending was skipped or rejected");
            Instant now = Instant.now();
            for (EmailDelivery delivery : claimed) {
                delivery.status = EmailDelivery.STATUS_SENT;
                delivery.sentAt = now;
                delivery.lastError = null;
                delivery.updatedAt = now;
                repository.save(delivery);
            }
            log.info("[EmailDelivery] Sent digest of {} notification(s) to {}", claimed.size(), claimed.get(0).recipientEmail);
        } catch (Exception ex) {
            claimed.forEach(delivery -> handleDeliveryFailure(delivery, ex));
        }
    }

    private Instant digestWindowEnd(Instant now) {
        long seconds = digestWindowMinutes * 60L;
        return Instant.ofEpochSecond(((now.getEpochSecond() / seconds) + 1) * seconds);
    }

    private static boolean isUrgent(String type) {
        return shouldDispatchImmediately(type)
                || "auth_otp_requested".equals(type)
                || "password_changed".equals(type)
                || "account_locked".equals(type);
    }

    private static boolean shouldDispatchImmediately(String type) {
        return "application_submitted".equals(type)
                || "interview_invited".equals(type)
                || "interview_updated".equals(type)
                || "interview_cancelled".equals(type);
    }

    private void handleDeliveryFailure(EmailDelivery delivery, Exception ex) {
        int nextRetry = delivery.retryCount + 1;
        delivery.retryCount = nextRetry;
        delivery.lastError = truncate(ex.getMessage());
        delivery.updatedAt = Instant.now();

        if (nextRetry >= delivery.maxRetries) {
            delivery.status = EmailDelivery.STATUS_FAILED_PERMANENT;
            log.error("[EmailDelivery] Delivery {} exhausted {} retries for {}. Marked FAILED_PERMANENT: {}",
                    delivery.id, delivery.maxRetries, delivery.recipientEmail, ex.getMessage());
        } else {
            long delaySeconds = (long) Math.min(1800, 30 * Math.pow(2, nextRetry - 1));
            delivery.status = EmailDelivery.STATUS_PENDING;
            delivery.nextRetryAt = Instant.now().plus(delaySeconds, ChronoUnit.SECONDS);
            log.warn("[EmailDelivery] Delivery {} failed (attempt {}/{}). Retrying at {}: {}",
                    delivery.id, nextRetry, delivery.maxRetries, delivery.nextRetryAt, ex.getMessage());
        }
        repository.save(delivery);
    }

    public static String buildEmailIdempotencyKey(String eventKey, String recipientId, String recipientEmail) {
        String source = "email:" + (eventKey != null ? eventKey : UUID.randomUUID().toString())
                + ":" + (recipientId != null ? recipientId : "")
                + ":" + (recipientEmail != null ? recipientEmail.trim().toLowerCase() : "");
        return UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String truncate(String msg) {
        if (msg == null) return "Unknown SMTP error";
        return msg.length() > 500 ? msg.substring(0, 500) : msg;
    }
}
