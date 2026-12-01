package com.searchjob.notification.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class StompJwtAuthenticationInterceptorTest {
    private static final String SECRET = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";

    @Test
    void authenticates_connect_with_valid_bearer_token() {
        JwtAuthenticationFilter jwt = new JwtAuthenticationFilter(SECRET);
        WebSocketConnectionRegistry registry = new WebSocketConnectionRegistry(
                4, mock(TaskScheduler.class), mock(StringRedisTemplate.class));
        StompJwtAuthenticationInterceptor interceptor = new StompJwtAuthenticationInterceptor(jwt, registry);
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setSessionId("session-1");
        accessor.setLeaveMutable(true);
        accessor.addNativeHeader("Authorization", "Bearer " + token());
        Message<byte[]> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        interceptor.preSend(message, mock(org.springframework.messaging.MessageChannel.class));

        assertThat(accessor.getUser()).isNotNull();
        assertThat(accessor.getUser().getName()).isEqualTo("user-1");
        assertThat(registry.activeConnections()).isEqualTo(1);
    }

    @Test
    void rejects_connect_without_token() {
        JwtAuthenticationFilter jwt = new JwtAuthenticationFilter(SECRET);
        StompJwtAuthenticationInterceptor interceptor = new StompJwtAuthenticationInterceptor(jwt,
                new WebSocketConnectionRegistry(4, mock(TaskScheduler.class), mock(StringRedisTemplate.class)));
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setSessionId("session-1");
        accessor.setLeaveMutable(true);
        Message<byte[]> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        assertThatThrownBy(() -> interceptor.preSend(message, mock(org.springframework.messaging.MessageChannel.class)))
                .isInstanceOf(BadCredentialsException.class);
    }

    private String token() {
        return Jwts.builder().subject("user-1").expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET))).compact();
    }
}
