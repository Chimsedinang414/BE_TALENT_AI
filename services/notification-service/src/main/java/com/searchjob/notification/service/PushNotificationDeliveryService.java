package com.searchjob.notification.service;

import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.Notification;
import com.searchjob.notification.domain.port.out.PushNotificationUseCase;
import com.searchjob.notification.entity.NotificationDevice;
import com.searchjob.notification.entity.PushDelivery;
import com.searchjob.notification.repository.NotificationDeviceRepository;
import com.searchjob.notification.repository.PushDeliveryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Service
public class PushNotificationDeliveryService implements PushNotificationUseCase {
    private static final Logger log = LoggerFactory.getLogger(PushNotificationDeliveryService.class);
    private final PushDeliveryRepository deliveries;
    private final NotificationDeviceRepository devices;
    private final MongoTemplate mongo;
    private final FirebaseMessaging messaging;

    public PushNotificationDeliveryService(
            PushDeliveryRepository deliveries,
            NotificationDeviceRepository devices,
            MongoTemplate mongo,
            ObjectProvider<FirebaseMessaging> messaging) {
        this.deliveries = deliveries;
        this.devices = devices;
        this.mongo = mongo;
        this.messaging = messaging.getIfAvailable();
    }

    @Override
    public void enqueue(com.searchjob.notification.entity.Notification notification, String eventKey) {
        if (messaging == null || devices.findAllByRecipientId(notification.recipientId).isEmpty()) return;
        String source = "push:" + eventKey + ":" + notification.recipientId;
        PushDelivery delivery = new PushDelivery();
        delivery.id = UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8)).toString();
        delivery.recipientId = notification.recipientId;
        delivery.notificationId = notification.id;
        delivery.type = notification.type;
        delivery.subject = notification.subject;
        delivery.body = notification.body;
        delivery.actionUrl = notification.actionUrl;
        delivery.nextRetryAt = Instant.now();
        delivery.createdAt = Instant.now();
        delivery.updatedAt = delivery.createdAt;
        try {
            deliveries.insert(delivery);
            String deliveryId = delivery.id;
            CompletableFuture.runAsync(() -> dispatch(deliveryId));
        } catch (DuplicateKeyException duplicate) {
            log.debug("[Push] Duplicate delivery ignored id={}", delivery.id);
        }
    }

    @Scheduled(fixedDelayString = "${notification.push.retry-interval-ms:600000}",
            initialDelayString = "${notification.push.retry-initial-delay-ms:60000}")
    public void dispatchDue() {
        if (messaging == null) return;
        deliveries.findByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
                        PushDelivery.PENDING, Instant.now(), PageRequest.of(0, 50))
                .forEach(delivery -> dispatch(delivery.id));
    }

    private void dispatch(String id) {
        Query claim = new Query(Criteria.where("id").is(id).and("status").is(PushDelivery.PENDING));
        PushDelivery delivery = mongo.findAndModify(claim,
                new Update().set("status", PushDelivery.SENDING).set("updatedAt", Instant.now()),
                FindAndModifyOptions.options().returnNew(true), PushDelivery.class);
        if (delivery == null) return;

        var recipientDevices = devices.findAllByRecipientId(delivery.recipientId);
        if (recipientDevices.isEmpty()) {
            delivery.status = PushDelivery.SENT;
            delivery.updatedAt = Instant.now();
            deliveries.save(delivery);
            return;
        }

        try {
            for (NotificationDevice device : recipientDevices) {
                Message message = Message.builder()
                        .setToken(device.token)
                        .setNotification(Notification.builder().setTitle(delivery.subject).setBody(delivery.body).build())
                        .putData("notificationId", delivery.notificationId)
                        .putData("type", delivery.type == null ? "system" : delivery.type)
                        .putData("actionUrl", delivery.actionUrl == null ? "" : delivery.actionUrl)
                        .build();
                try {
                    messaging.send(message);
                } catch (Exception ex) {
                    String messageText = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase();
                    if (messageText.contains("registration-token-not-registered")
                            || messageText.contains("unregistered")) {
                        devices.delete(device);
                    } else {
                        throw ex;
                    }
                }
            }
            delivery.status = PushDelivery.SENT;
            delivery.lastError = null;
            delivery.updatedAt = Instant.now();
            deliveries.save(delivery);
        } catch (Exception ex) {
            int retries = ++delivery.retryCount;
            delivery.lastError = ex.getMessage() == null ? "FCM send failed" : ex.getMessage().substring(0,
                    Math.min(500, ex.getMessage().length()));
            delivery.updatedAt = Instant.now();
            if (retries >= delivery.maxRetries) {
                delivery.status = PushDelivery.FAILED_PERMANENT;
            } else {
                delivery.status = PushDelivery.PENDING;
                delivery.nextRetryAt = Instant.now().plus(Math.min(1800, 30L << Math.min(retries - 1, 5)), ChronoUnit.SECONDS);
            }
            deliveries.save(delivery);
            log.warn("[Push] Delivery {} failed (attempt {}/{}): {}", id, retries, delivery.maxRetries,
                    delivery.lastError);
        }
    }
}
