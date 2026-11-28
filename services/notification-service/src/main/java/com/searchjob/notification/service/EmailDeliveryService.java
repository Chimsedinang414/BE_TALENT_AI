package com.searchjob.notification.service;

import com.searchjob.notification.channel.EmailChannelSender;
import com.searchjob.notification.entity.EmailDelivery;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.repository.EmailDeliveryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Decouples email sending from in-app notification persistence and Kafka offset commits.
 * Each email task has its own deterministic idempotency key and independent exponential-backoff retries.
 */
@Service
public class EmailDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(EmailDeliveryService.class);
    private static final int DEFAULT_MAX_RETRIES = 5;

    private final EmailDeliveryRepository repository;
    private final EmailService emailService;
    private final EmailDeliveryAsyncDispatcher asyncDispatcher;
    private final MongoTemplate mongoTemplate;
    private final int maxRetries;

    @Autowired
    public EmailDeliveryService(
            EmailDeliveryRepository repository,
            EmailService emailService,
            @Autowired(required = false) EmailDeliveryAsyncDispatcher asyncDispatcher,
            @Autowired(required = false) MongoTemplate mongoTemplate,
            @Value("${notification.email.max-retries:5}") int maxRetries) {
        this.repository = repository;
        this.emailService = emailService;
        this.asyncDispatcher = asyncDispatcher;
        this.mongoTemplate = mongoTemplate;
        this.maxRetries = Math.max(1, maxRetries);
    }

    public EmailDeliveryService(EmailDeliveryRepository repository, EmailService emailService) {
        this(repository, emailService, null, null, DEFAULT_MAX_RETRIES);
    }

    /**
     * Persists a dedicated idempotent email delivery job and triggers asynchronous delivery.
     * Failures when sending SMTP never propagate to the Kafka consumer thread.
     */
    public EmailDelivery enqueueAndDispatch(Notification notification, String eventKey) {
        if (notification == null || notification.recipientEmail == null || notification.recipientEmail.isBlank()) {
            return null;
        }

        String deliveryKey = buildEmailIdempotencyKey(eventKey, notification.recipientId, notification.recipientEmail);
        EmailDelivery delivery = new EmailDelivery();
        delivery.id = deliveryKey;
        delivery.notificationId = notification.id;
        delivery.recipientId = notification.recipientId;
        delivery.recipientEmail = notification.recipientEmail.trim();
        delivery.subject = notification.subject;
        delivery.htmlBody = EmailChannelSender.buildEmailTemplate(
                notification.subject, notification.body, notification.actionUrl);
        delivery.status = EmailDelivery.STATUS_PENDING;
        delivery.retryCount = 0;
        delivery.maxRetries = this.maxRetries;
        delivery.nextRetryAt = Instant.now();
        delivery.createdAt = Instant.now();
        delivery.updatedAt = Instant.now();

        try {
            delivery = repository.insert(delivery);
        } catch (DuplicateKeyException ex) {
            log.info("[EmailDelivery] Duplicate email delivery skipped idempotently: key={}", deliveryKey);
            return repository.findById(deliveryKey).orElse(delivery);
        }

        final String deliveryId = delivery.id;
        if (asyncDispatcher != null) {
            asyncDispatcher.dispatchAsync(() -> processDelivery(deliveryId));
        } else {
            processDelivery(deliveryId);
        }
        return delivery;
    }

    public void processDelivery(String deliveryId) {
        EmailDelivery delivery = claimForSending(deliveryId);
        if (delivery == null) {
            return;
        }

        try {
            boolean sent = emailService.sendEmailSync(
                    delivery.recipientEmail, delivery.subject, delivery.htmlBody);
            delivery.status = EmailDelivery.STATUS_SENT;
            delivery.sentAt = sent ? Instant.now() : null;
            delivery.lastError = null;
            delivery.updatedAt = Instant.now();
            repository.save(delivery);
        } catch (Exception ex) {
            handleDeliveryFailure(delivery, ex);
        }
    }

    @Scheduled(fixedDelayString = "${notification.email.retry-interval-ms:15000}")
    @ConditionalOnProperty(name = "notification.scheduling.enabled", havingValue = "true", matchIfMissing = true)
    public void retryPendingDeliveries() {
        List<EmailDelivery> due = repository.findByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
                EmailDelivery.STATUS_PENDING, Instant.now(), PageRequest.of(0, 50));
        for (EmailDelivery item : due) {
            processDelivery(item.id);
        }
    }

    private EmailDelivery claimForSending(String deliveryId) {
        if (mongoTemplate != null) {
            Query query = new Query(Criteria.where("_id").is(deliveryId)
                    .and("status").is(EmailDelivery.STATUS_PENDING));
            Update update = new Update()
                    .set("status", EmailDelivery.STATUS_SENDING)
                    .set("updated_at", Instant.now());
            return mongoTemplate.findAndModify(
                    query, update, FindAndModifyOptions.options().returnNew(true), EmailDelivery.class);
        }

        return repository.findById(deliveryId)
                .filter(d -> EmailDelivery.STATUS_PENDING.equals(d.status))
                .map(d -> {
                    d.status = EmailDelivery.STATUS_SENDING;
                    d.updatedAt = Instant.now();
                    return repository.save(d);
                })
                .orElse(null);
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
        if (msg == null) {
            return "Unknown SMTP error";
        }
        return msg.length() > 500 ? msg.substring(0, 500) : msg;
    }
}
