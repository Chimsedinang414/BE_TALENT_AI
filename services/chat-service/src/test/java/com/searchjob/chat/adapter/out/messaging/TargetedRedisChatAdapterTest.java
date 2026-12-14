package com.searchjob.chat.adapter.out.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.searchjob.chat.domain.port.out.RealtimeChatPort.RealtimeChatEvent;
import com.searchjob.chat.security.ChatWebSocketRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.Instant;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TargetedRedisChatAdapterTest {

    @Mock private ChatWebSocketRegistry registry;
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> valueOps;
    @Mock private SimpMessagingTemplate messaging;

    private TargetedRedisChatAdapter adapter;

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        adapter = new TargetedRedisChatAdapter(registry, redis, messaging, mapper);
    }

    @Test
    void should_deliverDirectlyInMemoryWithoutRedisPublish_when_recipientConnectedOnSameNode() {
        // Arrange
        when(registry.instanceId()).thenReturn("chat-node-1");
        when(registry.hasLocalSession("user-1")).thenReturn(true);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("chat:p:user-1")).thenReturn("chat-node-1");
        RealtimeChatEvent event = new RealtimeChatEvent("TYPING", "conv-1", Map.of("isTyping", true), Instant.now());

        // Act
        adapter.publishEventToUser("user-1", event);

        // Assert
        verify(messaging).convertAndSendToUser("user-1", "/queue/chat", event);
        verify(redis, never()).convertAndSend(anyString(), anyString());
    }

    @Test
    void should_unicastPublishOnlyToTargetNodeChannel_when_recipientConnectedOnRemoteNode() {
        // Arrange
        when(registry.instanceId()).thenReturn("chat-node-1");
        when(registry.hasLocalSession("user-2")).thenReturn(false);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("chat:p:user-2")).thenReturn("chat-node-2");
        RealtimeChatEvent event = new RealtimeChatEvent("READ_RECEIPT", "conv-1", Map.of("readerId", "u1"), Instant.now());

        // Act
        adapter.publishEventToUser("user-2", event);

        // Assert
        verify(redis).convertAndSend(eq("chat:node:chat-node-2"), anyString());
    }
}
