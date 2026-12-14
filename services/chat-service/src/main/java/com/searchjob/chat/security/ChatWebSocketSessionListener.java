package com.searchjob.chat.security;

import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * Releases socket slots and clears Redis presence immediately upon STOMP disconnect.
 */
@Component
public class ChatWebSocketSessionListener {

    private final ChatWebSocketRegistry registry;

    public ChatWebSocketSessionListener(ChatWebSocketRegistry registry) {
        this.registry = registry;
    }

    @EventListener
    public void onSessionDisconnect(SessionDisconnectEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        registry.unregister(accessor.getSessionId());
    }
}
