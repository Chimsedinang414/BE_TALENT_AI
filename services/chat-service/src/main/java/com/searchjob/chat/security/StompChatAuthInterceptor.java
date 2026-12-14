package com.searchjob.chat.security;

import io.jsonwebtoken.Claims;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Authenticates STOMP {@code CONNECT} frames with Bearer JWT and restricts client destinations
 * strictly to {@code /user/queue/chat} (subscribe) and {@code /app/chat.typing} (ephemeral send).
 */
@Component
public class StompChatAuthInterceptor implements ChannelInterceptor {

    private static final String ALLOWED_SUBSCRIBE_DEST = "/user/queue/chat";
    private static final String ALLOWED_SEND_DEST = "/app/chat.typing";

    private final JwtAuthenticationFilter jwtFilter;
    private final ChatWebSocketRegistry registry;

    public StompChatAuthInterceptor(JwtAuthenticationFilter jwtFilter, ChatWebSocketRegistry registry) {
        this.jwtFilter = jwtFilter;
        this.registry = registry;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            authenticateConnect(accessor);
            return message;
        }
        if (StompCommand.DISCONNECT.equals(accessor.getCommand())) {
            return message;
        }
        if (accessor.getUser() == null) {
            throw new BadCredentialsException("STOMP session is not authenticated");
        }
        if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())
                && !ALLOWED_SUBSCRIBE_DEST.equals(accessor.getDestination())) {
            throw new BadCredentialsException("Subscription destination is not allowed");
        }
        if (StompCommand.SEND.equals(accessor.getCommand())
                && !ALLOWED_SEND_DEST.equals(accessor.getDestination())) {
            throw new BadCredentialsException("STOMP SEND destination is not allowed");
        }
        return message;
    }

    private void authenticateConnect(StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new BadCredentialsException("Bearer token is required in STOMP CONNECT");
        }
        try {
            Claims claims = jwtFilter.parseToken(header.substring(7).trim());
            String userId = claims.getSubject();
            if (userId == null || userId.isBlank() || claims.getExpiration() == null) {
                throw new BadCredentialsException("Invalid JWT claims for STOMP CONNECT");
            }
            var auth = new UsernamePasswordAuthenticationToken(
                    userId, null, jwtFilter.extractAuthorities(claims));
            accessor.setUser(auth);
            registry.register(
                    userId,
                    accessor.getSessionId(),
                    claims.getExpiration().toInstant(),
                    claims.getId(),
                    claims.getIssuedAt() == null ? null : claims.getIssuedAt().toInstant());
        } catch (RuntimeException ex) {
            registry.unregister(accessor.getSessionId());
            throw new BadCredentialsException("STOMP JWT authentication failed", ex);
        }
    }
}
