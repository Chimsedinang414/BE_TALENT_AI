package com.searchjob.subscription.adapter.in.web;

import com.searchjob.subscription.domain.model.SubscriptionStatus;
import com.searchjob.subscription.domain.model.SubscriptionView;
import com.searchjob.subscription.application.port.in.SubscriptionUseCase;
import com.searchjob.subscription.adapter.in.web.GlobalExceptionHandler;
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

class SubscriptionWebAdapterTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        SubscriptionWebAdapter controller = new SubscriptionWebAdapter(new StubSubscriptionUseCase());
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

    private static class StubSubscriptionUseCase implements SubscriptionUseCase {
        @Override
        public SubscriptionView getCurrentSubscription(UUID userId) {
            return new SubscriptionView(
                    UUID.randomUUID(),
                    userId,
                    "BASIC",
                    "Gói Tiêu Chuẩn",
                    SubscriptionStatus.ACTIVE,
                    Instant.now().minusSeconds(86400),
                    Instant.now().plusSeconds(86400 * 29),
                    Map.of("MAX_POSTS", new SubscriptionView.QuotaDetail(10, 3, 7))
            );
        }

        @Override
        public void activateSubscription(UUID userId, String userEmail, String planIdOrCode,
                                         UUID orderId, Instant paymentTime) {
        }

        @Override
        public int expireOverdueSubscriptions() {
            return 0;
        }
    }
}
