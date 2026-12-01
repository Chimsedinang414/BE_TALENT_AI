package com.searchjob.notification.security;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Component
public class WebSocketSessionEvents {
    private final WebSocketConnectionRegistry connections;

    public WebSocketSessionEvents(WebSocketConnectionRegistry connections) {
        this.connections = connections;
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        connections.unregister(event.getSessionId());
    }
}
