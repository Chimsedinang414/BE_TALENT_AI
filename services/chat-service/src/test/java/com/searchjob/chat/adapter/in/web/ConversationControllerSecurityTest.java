package com.searchjob.chat.adapter.in.web;

import com.searchjob.chat.domain.model.UnreadSummary;
import com.searchjob.chat.domain.port.in.BulkMessageUseCase;
import org.springframework.http.MediaType;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

@WebMvcTest(controllers = {ConversationController.class, BulkMessageController.class, HealthController.class})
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

    @MockitoBean
    private BulkMessageUseCase bulk;

    private static final String BULK_PATH = "/api/v1/conversations/bulk-messages";
    private static final String REQUEST = """
            {"clientRequestId":"12345678-1234-4123-8123-000000000000",
             "applicationIds":["12345678-1234-4123-8123-000000000001"],"content":"Hello"}
            """;

    @Test
    void onlyRecruitersCanStartBulkRequests() throws Exception {
        for (String role : List.of("CANDIDATE", "ADMIN")) {
            mockMvc.perform(post(BULK_PATH).contentType(MediaType.APPLICATION_JSON).content(REQUEST)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + signToken("user", List.of(role), Instant.now().plusSeconds(60))))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(post(BULK_PATH).contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validatesIdsAndLimitsBeforeDispatch() throws Exception {
        String auth = "Bearer " + signToken("hr", List.of("RECRUITER"), Instant.now().plusSeconds(60));
        String id = "12345678-1234-4123-8123-000000000001";
        for (String invalid : List.of(REQUEST.replace(id, "bad"), REQUEST.replace("Hello", " "),
                REQUEST.replace("Hello", "x".repeat(2001)), REQUEST.replace("\"" + id + "\"", "null"),
                REQUEST.replace("\"" + id + "\"", ""), REQUEST.replace(id, String.join("\",\"", java.util.Collections.nCopies(51, id))))) {
            mockMvc.perform(post(BULK_PATH).contentType(MediaType.APPLICATION_JSON).content(invalid)
                    .header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isBadRequest());
        }
        org.mockito.Mockito.verifyNoInteractions(bulk);
        when(bulk.send(any())).thenReturn(new BulkMessageUseCase.Result("req", 1, 1, 0, 1, 0, List.of()));
        mockMvc.perform(post(BULK_PATH).contentType(MediaType.APPLICATION_JSON).content(REQUEST)
                .header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(1));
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
