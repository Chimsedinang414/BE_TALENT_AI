package com.searchjob.subscription.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.domain.model.UsageResult;
import com.searchjob.subscription.application.port.in.UsageUseCase;
import com.searchjob.subscription.dto.request.UsageConsumeRequest;
import com.searchjob.subscription.adapter.in.web.GlobalExceptionHandler;
import com.searchjob.subscription.domain.exception.QuotaExceededException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalUsageWebAdapterTest {

    private MockMvc mockMvc;
    private StubUsageUseCase usageUseCase;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        usageUseCase = new StubUsageUseCase();
        objectMapper = new ObjectMapper().findAndRegisterModules();
        InternalUsageWebAdapter controller = new InternalUsageWebAdapter(usageUseCase);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/internal/subscriptions/usage/consume returns 200 OK when quota available")
    void should_consume_quota_when_available() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID referenceId = UUID.randomUUID();
        UsageConsumeRequest request = new UsageConsumeRequest(userId, "MAX_POSTS", 1, referenceId);

        mockMvc.perform(post("/api/v1/internal/subscriptions/usage/consume")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowed").value(true))
                .andExpect(jsonPath("$.featureKey").value("MAX_POSTS"))
                .andExpect(jsonPath("$.currentUsage").value(4))
                .andExpect(jsonPath("$.limit").value(10))
                .andExpect(jsonPath("$.remaining").value(6));
        org.junit.jupiter.api.Assertions.assertEquals(referenceId, usageUseCase.consumedReferenceId);
    }

    @Test
    @DisplayName("POST /api/v1/internal/subscriptions/usage/consume returns actual usage when UNLIMITED")
    void should_return_actual_usage_when_unlimited() throws Exception {
        UUID userId = UUID.randomUUID();
        usageUseCase.simulateUnlimited = true;
        UsageConsumeRequest request = new UsageConsumeRequest(userId, "UNLIMITED_SEARCH", 2, null);

        mockMvc.perform(post("/api/v1/internal/subscriptions/usage/consume")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowed").value(true))
                .andExpect(jsonPath("$.currentUsage").value(12))
                .andExpect(jsonPath("$.limit").value(-1))
                .andExpect(jsonPath("$.remaining").value(-1));
    }

    @Test
    @DisplayName("POST /api/v1/internal/subscriptions/usage/consume returns 403 QUOTA_EXCEEDED when quota exhausted")
    void should_return_403_when_quota_exhausted() throws Exception {
        UUID userId = UUID.randomUUID();
        usageUseCase.simulateExceeded = true;
        UsageConsumeRequest request = new UsageConsumeRequest(userId, "MAX_POSTS", 1, null);

        mockMvc.perform(post("/api/v1/internal/subscriptions/usage/consume")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("QUOTA_EXCEEDED"))
                .andExpect(jsonPath("$.error.message").isNotEmpty());
    }

    @Test
    @DisplayName("POST /api/v1/internal/subscriptions/usage/consume returns 400 when validation fails")
    void should_return_400_when_validation_fails() throws Exception {
        String invalidBody = """
                {
                    "userId": null,
                    "featureKey": "",
                    "quantity": -1
                }
                """;

        mockMvc.perform(post("/api/v1/internal/subscriptions/usage/consume")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fieldErrors").isArray());
    }

    private static class StubUsageUseCase implements UsageUseCase {
        boolean simulateExceeded = false;
        boolean simulateUnlimited = false;
        UUID consumedReferenceId;

        @Override
        public UsageResult consumeUsage(
                UUID userId, String featureKey, int quantity, UUID referenceId) {
            consumedReferenceId = referenceId;
            return consumeUsage(userId, featureKey, quantity);
        }

        @Override
        public UsageResult consumeUsage(UUID userId, String featureKey, int quantity) {
            if (simulateExceeded) {
                throw new QuotaExceededException("Hết hạn mức " + featureKey, featureKey, 10, 10);
            }
            if (simulateUnlimited) {
                return new UsageResult(featureKey, 12, Integer.MAX_VALUE, Integer.MAX_VALUE, true);
            }
            return new UsageResult(featureKey, 4, 6, 10, false);
        }
    }
}
