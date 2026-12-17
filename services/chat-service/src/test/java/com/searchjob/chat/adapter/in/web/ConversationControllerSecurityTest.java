package com.searchjob.chat.adapter.in.web;

import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.MessageType;
import com.searchjob.chat.domain.model.UnreadSummary;
import com.searchjob.chat.domain.port.in.BulkMessageUseCase;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import com.searchjob.chat.domain.port.in.ConversationUseCase;
import com.searchjob.chat.domain.port.in.ConversationUseCase.DeleteMessageCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.EditMessageCommand;
import com.searchjob.chat.security.JwtAuthenticationFilter;
import com.searchjob.chat.security.SecurityConfig;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

    @Test
    void should_returnEditedMessageWithEditedFlag_when_senderPatchesMessage() throws Exception {
        String candidateJwt = signToken("cand-1", List.of("candidate"), Instant.now().plusSeconds(900));
        Instant createdAt = Instant.parse("2026-12-17T09:00:00Z");
        Instant editedAt = Instant.parse("2026-12-17T09:05:00Z");
        ChatMessage edited = new ChatMessage(
                "msg-1", "conv-1", "cand-1", "cmsg-1", MessageType.TEXT,
                "Nội dung mới", createdAt, createdAt.plusSeconds(86400), null, editedAt, null, null, null);
        when(chatUseCase.editMessage(new EditMessageCommand("cand-1", "conv-1", "msg-1", "Nội dung mới")))
                .thenReturn(edited);

        mockMvc.perform(patch("/api/v1/conversations/conv-1/messages/msg-1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Nội dung mới\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("msg-1"))
                .andExpect(jsonPath("$.content").value("Nội dung mới"))
                .andExpect(jsonPath("$.edited").value(true))
                .andExpect(jsonPath("$.editedAt").value("2026-12-17T09:05:00Z"))
                .andExpect(jsonPath("$.deleted").value(false));
    }

    @Test
    void should_returnValidationFailed_when_editContentIsBlank() throws Exception {
        String candidateJwt = signToken("cand-1", List.of("candidate"), Instant.now().plusSeconds(900));

        mockMvc.perform(patch("/api/v1/conversations/conv-1/messages/msg-1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    void should_returnDeletedMessageWithDeletedFlag_when_senderDeletesMessage() throws Exception {
        String recruiterJwt = signToken("rec-1", List.of("recruiter"), Instant.now().plusSeconds(900));
        Instant createdAt = Instant.parse("2026-12-17T09:00:00Z");
        Instant deletedAt = Instant.parse("2026-12-17T09:10:00Z");
        ChatMessage recalled = new ChatMessage(
                "msg-1", "conv-1", "rec-1", "cmsg-1", MessageType.TEXT,
                "", createdAt, createdAt.plusSeconds(86400), null, null, deletedAt, null, null);
        when(chatUseCase.deleteMessage(any(DeleteMessageCommand.class))).thenReturn(recalled);

        mockMvc.perform(delete("/api/v1/conversations/conv-1/messages/msg-1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("msg-1"))
                .andExpect(jsonPath("$.content").value(""))
                .andExpect(jsonPath("$.deleted").value(true))
                .andExpect(jsonPath("$.deletedAt").value("2026-12-17T09:10:00Z"))
                .andExpect(jsonPath("$.edited").value(false));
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
