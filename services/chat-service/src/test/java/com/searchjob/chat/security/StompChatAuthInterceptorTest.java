package com.searchjob.chat.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
class StompChatAuthInterceptorTest {

    private static final String SECRET = "test-jwt-secret-key-at-least-32-characters-long-2026";

    @Mock private ChatWebSocketRegistry registry;
    @Mock private MessageChannel channel;

    private StompChatAuthInterceptor interceptor;
    private SecretKey signingKey;

    @BeforeEach
    void setUp() {
        JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(SECRET, new ObjectMapper());
        interceptor = new StompChatAuthInterceptor(jwtFilter, registry);
        signingKey = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void should_authenticateStompConnect_when_validBearerJwtProvided() {
        String jwt = Jwts.builder()
                .subject("user-123")
                .claim("roles", List.of("candidate"))
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(900)))
                .signWith(signingKey)
                .compact();

        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setSessionId("sess-1");
        accessor.setLeaveMutable(true);
        accessor.addNativeHeader("Authorization", "Bearer " + jwt);
        Message<byte[]> msg = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        interceptor.preSend(msg, channel);

        assertThat(accessor.getUser()).isNotNull();
        assertThat(accessor.getUser().getName()).isEqualTo("user-123");
    }

    @Test
    void should_rejectDisallowedSubscribeDestination_when_clientSubscribesToForeignQueue() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setSessionId("sess-1");
        accessor.setDestination("/topic/broadcast");
        accessor.setUser(new UsernamePasswordAuthenticationToken("user-123", null, List.of()));
        Message<byte[]> msg = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        assertThatThrownBy(() -> interceptor.preSend(msg, channel))
                .isInstanceOf(BadCredentialsException.class);
    }
}
