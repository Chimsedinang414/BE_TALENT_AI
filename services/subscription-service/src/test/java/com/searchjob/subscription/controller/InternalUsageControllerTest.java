package com.searchjob.subscription.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.dto.request.UsageConsumeRequest;
import com.searchjob.subscription.dto.response.UsageConsumeResponse;
import com.searchjob.subscription.exception.GlobalExceptionHandler;
import com.searchjob.subscription.exception.QuotaExceededException;
import com.searchjob.subscription.service.SubscriptionService;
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

class InternalUsageControllerTest {

    private MockMvc mockMvc;
    private StubSubscriptionService subscriptionService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        subscriptionService = new StubSubscriptionService();
        objectMapper = new ObjectMapper().findAndRegisterModules();
        InternalUsageController controller = new InternalUsageController(subscriptionService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/internal/subscriptions/usage/consume returns 200 OK when quota available")
    void should_consume_quota_when_available() throws Exception {
        UUID userId = UUID.randomUUID();
        UsageConsumeRequest request = new UsageConsumeRequest(userId, "MAX_POSTS", 1);

        mockMvc.perform(post("/api/v1/internal/subscriptions/usage/consume")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowed").value(true))
                .andExpect(jsonPath("$.featureKey").value("MAX_POSTS"))
                .andExpect(jsonPath("$.currentUsage").value(4))
                .andExpect(jsonPath("$.limit").value(10))
                .andExpect(jsonPath("$.remaining").value(6));
    }

    @Test
    @DisplayName("POST /api/v1/internal/subscriptions/usage/consume returns 403 QUOTA_EXCEEDED when quota exhausted")
    void should_return_403_when_quota_exhausted() throws Exception {
        UUID userId = UUID.randomUUID();
        subscriptionService.simulateExceeded = true;
        UsageConsumeRequest request = new UsageConsumeRequest(userId, "MAX_POSTS", 1);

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

    private static class StubSubscriptionService extends SubscriptionService {
        boolean simulateExceeded = false;

        public StubSubscriptionService() {
            super(null, null, null, null);
        }

        @Override
        public UsageConsumeResponse consumeUsage(UUID userId, String featureKey, int requestedQuantity) {
            if (simulateExceeded) {
                throw new QuotaExceededException("Hết hạn mức " + featureKey, featureKey, 10, 10);
            }
            return new UsageConsumeResponse(true, featureKey, 4, 10, 6);
        }
    }
}

