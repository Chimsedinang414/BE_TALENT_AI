package com.searchjob.notification.adapter.out.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.notification.domain.port.out.NotificationCreatedPublisher;
import com.searchjob.notification.dto.NotificationResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class RedisNotificationCreatedPublisher implements NotificationCreatedPublisher {
    private static final Logger log = LoggerFactory.getLogger(RedisNotificationCreatedPublisher.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final String topic;

    public RedisNotificationCreatedPublisher(
            StringRedisTemplate redis,
            ObjectMapper mapper,
            @Value("${notification.redis.topic:searchjob.notifications.realtime}") String topic) {
        this.redis = redis;
        this.mapper = mapper;
        this.topic = topic;
    }

    @Override
    public void publish(String recipientId, NotificationResponse notification, long unreadCount) {
        try {
            String payload = mapper.writeValueAsString(
                    new RealtimeNotificationEnvelope(recipientId, notification, unreadCount));
            redis.convertAndSend(topic, payload);
        } catch (Exception ex) {
            // MongoDB remains the source of truth. REST catch-up recovers events if Redis is unavailable.
            log.warn("[WebSocket] Redis publish failed for notification {}; REST catch-up remains available",
                    notification.id());
        }
    }
}
