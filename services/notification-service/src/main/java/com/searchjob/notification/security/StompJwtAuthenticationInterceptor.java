package com.searchjob.notification.security;

import io.jsonwebtoken.Claims;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class StompJwtAuthenticationInterceptor implements ChannelInterceptor {
    private final JwtAuthenticationFilter jwt;
    private final WebSocketConnectionRegistry connections;

    public StompJwtAuthenticationInterceptor(JwtAuthenticationFilter jwt, WebSocketConnectionRegistry connections) {
        this.jwt = jwt;
        this.connections = connections;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) return message;

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String header = accessor.getFirstNativeHeader("Authorization");
            if (header == null || !header.startsWith("Bearer ")) {
                throw new BadCredentialsException("Bearer token is required in STOMP CONNECT");
            }
            try {
                Claims claims = jwt.parseToken(header.substring(7).trim());
                String userId = claims.getSubject();
                if (userId == null || userId.isBlank()) throw new BadCredentialsException("JWT subject is missing");
                if (claims.getExpiration() == null) throw new BadCredentialsException("JWT expiration is missing");
                var authentication = new UsernamePasswordAuthenticationToken(
                        userId, null, jwt.authorities(claims));
                accessor.setUser(authentication);
                connections.register(userId, accessor.getSessionId(),
                        claims.getExpiration().toInstant(), claims.getId(),
                        claims.getIssuedAt() == null ? null : claims.getIssuedAt().toInstant());
            } catch (RuntimeException ex) {
                connections.unregister(accessor.getSessionId());
                throw new BadCredentialsException("STOMP authentication failed", ex);
            }
        } else if (accessor.getUser() == null) {
            throw new BadCredentialsException("STOMP connection is not authenticated");
        } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            String destination = accessor.getDestination();
            if (!"/user/queue/notifications".equals(destination)) {
                throw new BadCredentialsException("Subscription destination is not allowed");
            }
        } else if (StompCommand.SEND.equals(accessor.getCommand())) {
            throw new BadCredentialsException("Client messages are not supported");
        }
        return message;
    }
}
