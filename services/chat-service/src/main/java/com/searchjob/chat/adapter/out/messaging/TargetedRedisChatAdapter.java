package com.searchjob.chat.adapter.out.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.chat.domain.port.out.RealtimeChatPort;
import com.searchjob.chat.security.ChatWebSocketRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Targeted node-routing realtime adapter:
 * - Delivers directly in-memory when the recipient is connected to THIS JVM (0 Redis Pub/Sub traffic).
 * - Unicast-publishes ONLY to {@code chat:node:{targetInstanceId}} when the recipient is on another JVM.
 * - Uses batched Redis {@code MGET} for inbox online presence checks to preserve the 96MB Redis instance.
 */
@Component
public class TargetedRedisChatAdapter implements RealtimeChatPort, MessageListener {

    public static final String NODE_CHANNEL_PREFIX = "chat:node:";
    private static final String USER_QUEUE_DESTINATION = "/queue/chat";
    private static final Logger log = LoggerFactory.getLogger(TargetedRedisChatAdapter.class);

    private final ChatWebSocketRegistry registry;
    private final StringRedisTemplate redis;
    private final SimpMessagingTemplate messaging;
    private final ObjectMapper mapper;

    public TargetedRedisChatAdapter(
            ChatWebSocketRegistry registry,
            StringRedisTemplate redis,
            SimpMessagingTemplate messaging,
            ObjectMapper mapper) {
        this.registry = registry;
        this.redis = redis;
        this.messaging = messaging;
        this.mapper = mapper;
    }

    public String localNodeChannel() {
        return NODE_CHANNEL_PREFIX + registry.instanceId();
    }

    @Override
    public boolean isUserOnline(String userId) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        if (registry.hasLocalSession(userId)) {
            return true;
        }
        try {
            return Boolean.TRUE.equals(redis.hasKey(ChatWebSocketRegistry.PRESENCE_KEY_PREFIX + userId));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Override
    public Set<String> findOnlineUsers(Collection<String> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Set.of();
        }
        Set<String> online = new HashSet<>();
        List<String> remoteLookupUsers = new ArrayList<>();
        List<String> remoteLookupKeys = new ArrayList<>();

        for (String uid : userIds) {
            if (registry.hasLocalSession(uid)) {
                online.add(uid);
            } else {
                remoteLookupUsers.add(uid);
                remoteLookupKeys.add(ChatWebSocketRegistry.PRESENCE_KEY_PREFIX + uid);
            }
        }
        if (remoteLookupKeys.isEmpty()) {
            return Set.copyOf(online);
        }
        try {
            List<String> values = redis.opsForValue().multiGet(remoteLookupKeys);
            if (values != null) {
                for (int i = 0; i < values.size(); i++) {
                    if (values.get(i) != null && !values.get(i).isBlank()) {
                        online.add(remoteLookupUsers.get(i));
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Degrade gracefully to local presence on transient Redis outage.
        }
        return Set.copyOf(online);
    }

    @Override
    public void publishEventToUser(String recipientId, RealtimeChatEvent event) {
        if (registry.hasLocalSession(recipientId)) {
            messaging.convertAndSendToUser(recipientId, USER_QUEUE_DESTINATION, event);
        }
        try {
            String targetNode = redis.opsForValue().get(ChatWebSocketRegistry.PRESENCE_KEY_PREFIX + recipientId);
            if (targetNode != null && !targetNode.isBlank() && !registry.instanceId().equals(targetNode)) {
                NodeEnvelope envelope = new NodeEnvelope(recipientId, event);
                redis.convertAndSend(NODE_CHANNEL_PREFIX + targetNode, mapper.writeValueAsString(envelope));
            }
        } catch (Exception ex) {
            log.warn("event=chat_redis_fanout_skipped conversationId={} reason={}",
                    event.conversationId(), ex.getMessage());
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            NodeEnvelope envelope = mapper.readValue(message.getBody(), NodeEnvelope.class);
            if (registry.hasLocalSession(envelope.recipientId())) {
                messaging.convertAndSendToUser(envelope.recipientId(), USER_QUEUE_DESTINATION, envelope.event());
            }
        } catch (Exception ex) {
            log.error("event=chat_redis_fanout_deserialize_failed reason={}", ex.getMessage());
        }
    }

    public record NodeEnvelope(String recipientId, RealtimeChatEvent event) {}
}
