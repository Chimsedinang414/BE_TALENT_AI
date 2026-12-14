package com.searchjob.chat.config;

import com.searchjob.chat.security.ChatWebSocketRegistry;
import com.searchjob.chat.security.StompChatAuthInterceptor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

import java.util.Arrays;

/**
 * STOMP WebSocket configuration tuned for low Mobile battery drain (25s heartbeats) and small frame buffers (16KB cap).
 */
@Configuration
@EnableWebSocketMessageBroker
public class ChatWebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final int MAX_WS_MESSAGE_SIZE_BYTES = 16 * 1024;
    private static final int SEND_BUFFER_LIMIT_BYTES = 128 * 1024;
    private static final int SEND_TIME_LIMIT_MS = 10_000;

    private final StompChatAuthInterceptor authInterceptor;
    private final ChatWebSocketRegistry registry;
    private final TaskScheduler messageBrokerTaskScheduler;
    private final String[] allowedOrigins;
    private final long heartbeatMs;

    public ChatWebSocketConfig(
            StompChatAuthInterceptor authInterceptor,
            ChatWebSocketRegistry registry,
            @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler messageBrokerTaskScheduler,
            @Value("${chat.websocket.allowed-origins}") String allowedOrigins,
            @Value("${chat.websocket.heartbeat-ms:25000}") long heartbeatMs) {
        this.authInterceptor = authInterceptor;
        this.registry = registry;
        this.messageBrokerTaskScheduler = messageBrokerTaskScheduler;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isBlank())
                .toArray(String[]::new);
        this.heartbeatMs = Math.max(10_000L, heartbeatMs);
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry endpoints) {
        endpoints.addEndpoint("/ws/chat").setAllowedOriginPatterns(allowedOrigins);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry broker) {
        broker.enableSimpleBroker("/queue")
                .setHeartbeatValue(new long[]{heartbeatMs, heartbeatMs})
                .setTaskScheduler(messageBrokerTaskScheduler);
        broker.setUserDestinationPrefix("/user");
        broker.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(authInterceptor);
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration transport) {
        transport.setMessageSizeLimit(MAX_WS_MESSAGE_SIZE_BYTES)
                .setSendBufferSizeLimit(SEND_BUFFER_LIMIT_BYTES)
                .setSendTimeLimit(SEND_TIME_LIMIT_MS)
                .addDecoratorFactory((WebSocketHandler handler) -> new WebSocketHandlerDecorator(handler) {
                    @Override
                    public void afterConnectionEstablished(org.springframework.web.socket.WebSocketSession session)
                            throws Exception {
                        registry.trackSocket(session);
                        super.afterConnectionEstablished(session);
                    }
                });
    }
}
