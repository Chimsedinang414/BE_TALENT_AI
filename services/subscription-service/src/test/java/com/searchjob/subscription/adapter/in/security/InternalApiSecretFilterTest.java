package com.searchjob.subscription.adapter.in.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class InternalApiSecretFilterTest {

    private static final String SECRET = "test-internal-secret-2026";
    private InternalApiSecretFilter filter;
    private AtomicBoolean chainCalled;
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        filter = new InternalApiSecretFilter(SECRET);
        chainCalled = new AtomicBoolean(false);
        filterChain = (ServletRequest request, ServletResponse response) -> chainCalled.set(true);
    }

    @Test
    @DisplayName("should block /api/v1/internal request with 401 when X-Internal-Secret is missing")
    void should_block_when_header_missing() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/internal/subscriptions/usage/consume");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("UNAUTHORIZED");
        assertThat(chainCalled.get()).isFalse();
    }

    @Test
    @DisplayName("should block /api/v1/internal request with 401 when X-Internal-Secret is invalid")
    void should_block_when_header_invalid() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/internal/subscriptions/usage/consume");
        request.addHeader("X-Internal-Secret", "wrong-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("UNAUTHORIZED");
        assertThat(chainCalled.get()).isFalse();
    }

    @Test
    @DisplayName("should allow /api/v1/internal request when X-Internal-Secret matches")
    void should_allow_when_header_valid() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/internal/subscriptions/usage/consume");
        request.addHeader("X-Internal-Secret", SECRET);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chainCalled.get()).isTrue();
    }

    @Test
    @DisplayName("should bypass filter for non-internal endpoints")
    void should_bypass_for_public_endpoints() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/plans");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chainCalled.get()).isTrue();
    }
}
