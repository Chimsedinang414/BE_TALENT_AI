package com.searchjob.notification.service;

import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.searchjob.notification.domain.port.out.PushNotificationUseCase;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.NotificationDevice;
import com.searchjob.notification.entity.NotificationType;
import com.searchjob.notification.entity.NotificationPreferences;
import com.searchjob.notification.entity.PushDelivery;
import com.searchjob.notification.repository.NotificationDeviceRepository;
import com.searchjob.notification.repository.NotificationPreferencesRepository;
import com.searchjob.notification.repository.PushDeliveryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Service
public class PushNotificationDeliveryService implements PushNotificationUseCase {
    private static final Logger log = LoggerFactory.getLogger(PushNotificationDeliveryService.class);
    private final PushDeliveryRepository deliveries;
    private final NotificationDeviceRepository devices;
    private final NotificationPreferencesRepository preferences;
    private final MongoTemplate mongo;
    private final FirebaseMessaging messaging;

    public PushNotificationDeliveryService(
            PushDeliveryRepository deliveries, NotificationDeviceRepository devices,
            NotificationPreferencesRepository preferences, MongoTemplate mongo,
            ObjectProvider<FirebaseMessaging> messaging) {
        this.deliveries = deliveries;
        this.devices = devices;
        this.preferences = preferences;
        this.mongo = mongo;
        this.messaging = messaging.getIfAvailable();
    }

    @Override
    public void enqueue(Notification notification, String eventKey) {
        if (messaging == null) return;
        List<String> targets = deviceIds(notification.recipientId);
        if (targets.isEmpty()) return;
        String source = "push:" + eventKey + ":" + notification.recipientId;
        PushDelivery delivery = new PushDelivery();
        delivery.id = UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8)).toString();
        delivery.recipientId = notification.recipientId;
        delivery.notificationId = notification.id;
        delivery.type = notification.type;
        delivery.subject = notification.subject;
        delivery.body = notification.body;
        delivery.actionUrl = notification.actionUrl;
        delivery.data = AndroidPushPayload.routingData(notification);
        delivery.pendingDeviceIds = targets;
        delivery.nextRetryAt = Instant.now();
        delivery.createdAt = Instant.now();
        delivery.updatedAt = delivery.createdAt;
        try {
            deliveries.insert(delivery);
            CompletableFuture.runAsync(() -> dispatch(delivery.id));
        } catch (DuplicateKeyException duplicate) {
            log.debug("[Push] Duplicate delivery ignored id={}", delivery.id);
        }
    }

    private List<String> deviceIds(String recipientId) {
        return devices.findAllByRecipientId(recipientId).stream().map(device -> device.id).toList();
    }

    @Scheduled(fixedDelayString = "${notification.push.retry-interval-ms:600000}",
            initialDelayString = "${notification.push.retry-initial-delay-ms:60000}")
    public void dispatchDue() {
        if (messaging == null) return;
        // Recover unfinished claims after a process restart, retaining per-device progress.
        Instant now = Instant.now();
        mongo.updateMulti(new Query(Criteria.where("status").is(PushDelivery.SENDING)
                        .and("updatedAt").lt(now.minusSeconds(900))),
                new Update().set("status", PushDelivery.PENDING).set("nextRetryAt", now).unset("claimId"),
                PushDelivery.class);
        deliveries.findByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
                        PushDelivery.PENDING, now, PageRequest.of(0, 50))
                .forEach(delivery -> dispatch(delivery.id));
    }

    private void dispatch(String id) {
        try {
            Query query = new Query(Criteria.where("id").is(id).and("status").is(PushDelivery.PENDING)
                    .and("nextRetryAt").lte(Instant.now()));
            PushDelivery delivery = mongo.findAndModify(query,
                    new Update().set("status", PushDelivery.SENDING).set("updatedAt", Instant.now())
                            .set("claimId", UUID.randomUUID().toString()),
                    FindAndModifyOptions.options().returnNew(true), PushDelivery.class);
            if (delivery != null) sendPending(delivery);
        } catch (RuntimeException ex) {
            // Mongo errors may contain device tokens. Log only the class and retry via claim recovery.
            log.warn("[Push] Dispatch interrupted id={} error={}", id, ex.getClass().getSimpleName());
        }
    }

    private void sendPending(PushDelivery delivery) {
        var channels = preferences.findById(delivery.recipientId).map(pref -> pref.preferences)
                .map(settings -> settings.get(delivery.type)).orElseGet(NotificationPreferences.Channels::enabledByDefault);
        List<String> pending = new ArrayList<>(delivery.pendingDeviceIds == null
                ? deviceIds(delivery.recipientId) : delivery.pendingDeviceIds);
        if (!channels.push() || NotificationType.AUTH_OTP_REQUESTED.getCode().equals(delivery.type)) pending.clear();

        Query claim = new Query(Criteria.where("id").is(delivery.id).and("claimId").is(delivery.claimId));
        String retryError = null;
        for (String deviceId : List.copyOf(pending)) {
            // Re-read the current owner and token on every attempt, including after logout or rotation.
            var device = devices.findByIdAndRecipientId(deviceId, delivery.recipientId);
            if (device.isPresent()) {
                String error = send(delivery, device.get());
                if (error != null) {
                    retryError = error;
                    continue;
                }
            }
            pending.remove(deviceId);
            Update progress = new Update().set("pendingDeviceIds", pending).set("updatedAt", Instant.now())
                    .set("permanentError", delivery.permanentError).set("acceptedCount", delivery.acceptedCount);
            if (mongo.updateFirst(claim, progress, PushDelivery.class).getMatchedCount() == 0) return;
        }

        if (!pending.isEmpty()) delivery.retryCount++;
        boolean retry = !pending.isEmpty() && delivery.retryCount < delivery.maxRetries;
        String error = retryError == null ? delivery.permanentError : retryError;
        String status;
        if (retry) status = PushDelivery.PENDING;
        else if (error != null) status = PushDelivery.FAILED_PERMANENT;
        else status = delivery.acceptedCount > 0 ? PushDelivery.SENT : PushDelivery.SKIPPED;
        Update finish = new Update().set("status", status).set("pendingDeviceIds", pending)
                .set("retryCount", delivery.retryCount).set("lastError", error)
                .set("updatedAt", Instant.now()).unset("claimId");
        if (retry) finish.set("nextRetryAt", Instant.now().plusSeconds(60L << Math.min(delivery.retryCount - 1, 5)));
        mongo.updateFirst(claim, finish, PushDelivery.class);
        log.info("[Push] Delivery id={} status={} pending={} error={}", delivery.id, status, pending.size(), error);
    }

    // Return a retryable code only. Permanent failures must not block the other devices.
    private String send(PushDelivery delivery, NotificationDevice device) {
        try {
            messaging.send(AndroidPushPayload.build(delivery, device.token));
            delivery.acceptedCount++;
            log.info("[Push] FCM accepted delivery={} device={}", delivery.id, device.id);
            return null;
        } catch (FirebaseMessagingException ex) {
            MessagingErrorCode code = ex.getMessagingErrorCode();
            log.warn("[Push] FCM rejected delivery={} device={} code={}", delivery.id, device.id, code);
            if (code == MessagingErrorCode.UNREGISTERED) {
                // A new token may have been registered while Firebase processed the old one.
                mongo.remove(new Query(Criteria.where("id").is(device.id).and("recipientId").is(device.recipientId)
                        .and("token").is(device.token)), NotificationDevice.class);
            } else if (code == MessagingErrorCode.INVALID_ARGUMENT || code == MessagingErrorCode.SENDER_ID_MISMATCH
                    || code == MessagingErrorCode.THIRD_PARTY_AUTH_ERROR) {
                // INVALID_ARGUMENT can describe a payload error, so keep the registration.
                delivery.permanentError = code.name();
            } else {
                return code == null ? "FCM_ERROR" : code.name();
            }
        } catch (IllegalArgumentException ex) {
            delivery.permanentError = "INVALID_PAYLOAD";
        } catch (RuntimeException ex) {
            return "FCM_SEND_FAILED";
        }
        return null;
    }
}
