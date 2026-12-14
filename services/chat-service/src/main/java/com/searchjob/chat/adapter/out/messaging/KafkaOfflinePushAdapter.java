package com.searchjob.chat.adapter.out.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.chat.domain.port.out.OfflinePushNotificationPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Publishes debounced {@code chat_message} notification commands to {@code notification-service} via Kafka
 * when the recipient is offline. Coalesces bursts with a 60s Redis cooldown and never sends email.
 */
@Component
public class KafkaOfflinePushAdapter implements OfflinePushNotificationPort {

    private static final String COOLDOWN_PREFIX = "chat:push_cd:";
    private static final Logger log = LoggerFactory.getLogger(KafkaOfflinePushAdapter.class);

    private final StringRedisTemplate redis;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;
    private final String topic;
    private final Duration cooldown;

    public KafkaOfflinePushAdapter(
            StringRedisTemplate redis,
            KafkaTemplate<String, String> kafka,
            ObjectMapper mapper,
            @Value("${chat.kafka.notification-commands-topic:searchjob.notification.commands}") String topic,
            @Value("${chat.limits.push-cooldown-seconds:60}") long cooldownSeconds) {
        this.redis = redis;
        this.kafka = kafka;
        this.mapper = mapper;
        this.topic = topic;
        this.cooldown = Duration.ofSeconds(Math.max(5, cooldownSeconds));
    }

    @Override
    public void notifyOfflineRecipientIfAllowed(OfflinePushRequest request) {
        if (!acquireCooldownSlot(request.conversationId(), request.recipientId())) {
            return;
        }
        try {
            Map<String, Object> command = new LinkedHashMap<>();
            command.put("event_id", "chat-msg:" + request.messageId());
            command.put("recipient_id", request.recipientId());
            command.put("type", "chat_message");
            command.put("channel", "in_app");
            command.put("subject", "Tin nhắn mới từ " + request.senderDisplayName());
            command.put("body", "Bạn có tin nhắn mới về vị trí " + request.jobTitle() + ".");
            command.put("action_url", "/chat/" + request.conversationId());

            kafka.send(topic, request.recipientId(), mapper.writeValueAsString(command));
        } catch (Exception ex) {
            log.warn("event=chat_offline_push_enqueue_failed conversationId={} reason={}",
                    request.conversationId(), ex.getMessage());
        }
    }

    private boolean acquireCooldownSlot(String conversationId, String recipientId) {
        String key = COOLDOWN_PREFIX + conversationId + ":" + recipientId;
        try {
            Boolean acquired = redis.opsForValue().setIfAbsent(key, "1", cooldown);
            return Boolean.TRUE.equals(acquired);
        } catch (RuntimeException ex) {
            return true;
        }
    }
}
