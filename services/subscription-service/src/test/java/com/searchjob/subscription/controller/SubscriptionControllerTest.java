package com.searchjob.subscription.controller;

import com.searchjob.subscription.dto.response.QuotaInfo;
import com.searchjob.subscription.dto.response.SubscriptionResponse;
import com.searchjob.subscription.exception.GlobalExceptionHandler;
import com.searchjob.subscription.service.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SubscriptionControllerTest {

    private MockMvc mockMvc;
    private StubSubscriptionService subscriptionService;

    @BeforeEach
    void setUp() {
        subscriptionService = new StubSubscriptionService();
        SubscriptionController controller = new SubscriptionController(subscriptionService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/subscriptions/me returns 200 OK with subscription and quotas")
    void should_return_my_subscription() throws Exception {
        UUID userId = UUID.randomUUID();
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

        mockMvc.perform(get("/api/v1/subscriptions/me").principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.plan.code").value("BASIC"))
                .andExpect(jsonPath("$.quotas.MAX_POSTS.limit").value(10))
                .andExpect(jsonPath("$.quotas.MAX_POSTS.used").value(3))
                .andExpect(jsonPath("$.quotas.MAX_POSTS.remaining").value(7));
    }

    private static class StubSubscriptionService extends SubscriptionService {
        public StubSubscriptionService() {
            super(null, null, null, null);
        }

        @Override
        public SubscriptionResponse getCurrentSubscription(UUID userId) {
            return new SubscriptionResponse(
                    UUID.randomUUID(),
                    new SubscriptionResponse.PlanSummary("BASIC", "Gói Tiêu Chuẩn"),
                    "ACTIVE",
                    Instant.now().minusSeconds(86400),
                    Instant.now().plusSeconds(86400 * 29),
                    29,
                    Map.of("MAX_POSTS", new QuotaInfo(10, 3, 7))
            );
        }
    }
}

