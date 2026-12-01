package com.searchjob.notification.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.notification.adapter.out.messaging.RealtimeNotificationEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
public class RedisNotificationFanout implements MessageListener {
    private static final Logger log = LoggerFactory.getLogger(RedisNotificationFanout.class);
    private final ObjectMapper mapper;
    private final SimpMessagingTemplate messaging;

    public RedisNotificationFanout(ObjectMapper mapper, SimpMessagingTemplate messaging) {
        this.mapper = mapper;
        this.messaging = messaging;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            RealtimeNotificationEnvelope envelope = mapper.readValue(message.getBody(), RealtimeNotificationEnvelope.class);
            messaging.convertAndSendToUser(envelope.recipientId(), "/queue/notifications", envelope);
        } catch (Exception ex) {
            log.error("[WebSocket] Could not fan out Redis notification event", ex);
        }
    }
}
