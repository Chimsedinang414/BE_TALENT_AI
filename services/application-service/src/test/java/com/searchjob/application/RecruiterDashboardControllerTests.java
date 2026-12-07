package com.searchjob.application;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.infrastructure.configuration.security.*;
import com.searchjob.application.interfaceadapter.controller.rest.*;
import com.searchjob.application.interfaceadapter.presenter.rest.*;
import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.usecase.gateway.*;
import com.searchjob.application.usecase.interactor.*;
import com.searchjob.application.usecase.model.RecruiterStatistics.*;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers=RecruiterDashboardController.class, properties="jwt.secret=dashboard-test-signing-secret-with-32-bytes!")
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, ApiErrors.class,
        RecruiterSummaryPresenter.class, RecruiterTrendsPresenter.class, RecruiterDashboardControllerTests.UseCases.class})
class RecruiterDashboardControllerTests {
    static final String BASE = "/api/v1/recruiter/dashboard";
    static final String SECRET = "dashboard-test-signing-secret-with-32-bytes!";
    static final Instant NOW = Instant.parse("2026-12-07T05:00:00Z");
    static final UUID COMPANY = UUID.randomUUID();
    MockMvc mvc;
    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy security;
    @MockitoBean ApplicationQueries queries;
    @MockitoBean ProfileGateway profiles;

    @TestConfiguration(proxyBeanMethods=false)
    @EnableWebSecurity
    static class UseCases {
        @Bean GetRecruiterSummary summary(ApplicationQueries queries, ProfileGateway profiles) {
            return new GetRecruiterSummaryInteractor(queries, profiles);
        }
        @Bean GetRecruiterApplicationTrends trends(ApplicationQueries queries, ProfileGateway profiles) {
            return new GetRecruiterApplicationTrendsInteractor(queries, profiles, Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }

    String token(String role, String permission) {
        return "Bearer " + Jwts.builder().subject(UUID.randomUUID().toString())
                .claim("roles", List.of(role)).claim("permissions", permission == null ? List.of() : List.of(permission))
                .expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(Keys.hmacShaKeyFor(signingKey())).compact();
    }

    byte[] signingKey() {
        // Match the existing Auth-compatible key derivation in JwtAuthenticationFilter.
        try {
            byte[] decoded = Decoders.BASE64.decode(SECRET);
            if (decoded.length >= 32) return decoded;
        } catch (RuntimeException ignored) { }
        return SECRET.getBytes(StandardCharsets.UTF_8);
    }

    @BeforeEach void company() {
        // Register the security chain once, without also registering its JWT filter as a servlet filter.
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        when(profiles.ownCompany(anyString())).thenReturn(COMPANY);
    }

    @ParameterizedTest @ValueSource(strings={"/summary", "/application-trends"})
    void requiresValidRecruiterAndReadPermission(String path) throws Exception {
        mvc.perform(get(BASE + path)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + path).header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + path).header("Authorization", token("CANDIDATE", "application:read"))).andExpect(status().isForbidden());
        mvc.perform(get(BASE + path).header("Authorization", token("RECRUITER", null))).andExpect(status().isForbidden());
        mvc.perform(get(BASE + path).header("Authorization", token("RECRUITER", "application:update"))).andExpect(status().isForbidden());
        verifyNoInteractions(queries, profiles);
    }

    @Test void summaryReturnsEnvelopeAndIgnoresClientSuppliedCompanyScope() throws Exception {
        String bearer = token("RECRUITER", "application:read");
        when(queries.recruiterSummary(COMPANY)).thenReturn(new Summary(20, 4, 3, 2));
        mvc.perform(get(BASE + "/summary").header("Authorization", bearer).param("companyId", UUID.randomUUID().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalApplications").value(20))
                .andExpect(jsonPath("$.data.reviewing").value(4)).andExpect(jsonPath("$.data.hired").value(3))
                .andExpect(jsonPath("$.data.rejected").value(2));
        verify(profiles).ownCompany(bearer); verify(queries).recruiterSummary(COMPANY);
    }

    @Test void defaultPeriodIsSixMonthsAndWildcardPermissionWorks() throws Exception {
        when(queries.recruiterApplicationCounts(COMPANY, Instant.parse("2026-06-30T17:00:00Z"), NOW, false))
                .thenReturn(new Counts(2, List.of(new Bucket(LocalDate.parse("2026-10-01"), 2))));
        mvc.perform(get(BASE + "/application-trends").header("Authorization", token("RECRUITER", "application:*")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.period").value("6m"))
                .andExpect(jsonPath("$.data.interval").value("month"))
                .andExpect(jsonPath("$.data.timezone").value("Asia/Ho_Chi_Minh"))
                .andExpect(jsonPath("$.data.from").value("2026-06-30T17:00:00Z"))
                .andExpect(jsonPath("$.data.to").value(NOW.toString()))
                .andExpect(jsonPath("$.data.totalApplications").value(2))
                .andExpect(jsonPath("$.data.buckets.length()").value(6))
                .andExpect(jsonPath("$.data.buckets[3].date").value("2026-10-01"))
                .andExpect(jsonPath("$.data.buckets[3].count").value(2))
                .andExpect(jsonPath("$.data.buckets[5].count").value(0));
    }

    @ParameterizedTest @ValueSource(strings={"1m", "2m", "3m", "6m", "1y", "all"})
    void allSupportedPeriodsAreAccepted(String period) throws Exception {
        when(queries.recruiterApplicationCounts(eq(COMPANY), nullable(Instant.class), eq(NOW), anyBoolean()))
                .thenReturn(new Counts(0, List.of()));
        mvc.perform(get(BASE + "/application-trends").param("period", period)
                .header("Authorization", token("RECRUITER", "application:read")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.period").value(period))
                .andExpect(jsonPath("$.data.totalApplications").value(0));
    }

    @Test void invalidPeriodReturns400AndNoCompanyOrSearchQuery() throws Exception {
        mvc.perform(get(BASE + "/application-trends").param("period", "4m")
                .header("Authorization", token("RECRUITER", "application:read")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        verifyNoInteractions(profiles, queries);
    }

    @Test void missingCompanyAndSearchOutageAreNotShownAsZero() throws Exception {
        String bearer = token("RECRUITER", "application:read");
        when(profiles.ownCompany(bearer)).thenThrow(new ApplicationException(ApplicationException.Kind.NOT_FOUND, "COMPANY_NOT_FOUND", "No company"));
        mvc.perform(get(BASE + "/summary").header("Authorization", bearer))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("COMPANY_NOT_FOUND"));
        doReturn(COMPANY).when(profiles).ownCompany(bearer);
        when(queries.recruiterSummary(COMPANY)).thenThrow(ApplicationException.unavailable("Application search"));
        mvc.perform(get(BASE + "/summary").header("Authorization", bearer))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error.code").value("DEPENDENCY_UNAVAILABLE"));
    }
}
