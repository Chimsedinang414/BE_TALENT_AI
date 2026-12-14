package com.searchjob.chat.adapter.in.web;

import com.searchjob.chat.domain.model.UnreadSummary;
import com.searchjob.chat.domain.port.in.ConversationUseCase;
import com.searchjob.chat.security.JwtAuthenticationFilter;
import com.searchjob.chat.security.SecurityConfig;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ConversationController.class, HealthController.class})
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = "jwt.secret=test-jwt-secret-key-at-least-32-characters-long-2026")
class ConversationControllerSecurityTest {

    private static final String SECRET = "test-jwt-secret-key-at-least-32-characters-long-2026";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ConversationUseCase chatUseCase;

    @Test
    void should_denyAdminRoleFromAccessingConversations_toGuaranteeZeroAdminPrivacy() throws Exception {
        String adminJwt = signToken("admin-1", List.of("ADMIN"), Instant.now().plusSeconds(900));

        mockMvc.perform(get("/api/v1/conversations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CHAT_FORBIDDEN"));
    }

    @Test
    void should_returnSessionExpired_when_accessTokenIsExpired() throws Exception {
        String expiredJwt = signToken("cand-1", List.of("CANDIDATE"), Instant.now().minusSeconds(60));

        mockMvc.perform(get("/api/v1/conversations/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredJwt))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SESSION_EXPIRED"));
    }

    @Test
    void should_returnUnreadSummary_when_authenticatedCandidateCallsUnreadEndpoint() throws Exception {
        String candidateJwt = signToken("cand-1", List.of("candidate"), Instant.now().plusSeconds(900));
        when(chatUseCase.getUnreadSummary("cand-1")).thenReturn(new UnreadSummary(2, 5));

        mockMvc.perform(get("/api/v1/conversations/unread-count")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadConversations").value(2))
                .andExpect(jsonPath("$.totalUnreadMessages").value(5));
    }

    private static String signToken(String subject, List<String> roles, Instant expiration) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject(subject)
                .claim("roles", roles)
                .issuedAt(Date.from(Instant.now().minusSeconds(120)))
                .expiration(Date.from(expiration))
                .signWith(key)
                .compact();
    }
}
