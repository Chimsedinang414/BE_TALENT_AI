package com.searchjob.company;

import com.searchjob.company.adapter.out.messaging.CompanyEventOutbox;
import com.searchjob.company.adapter.out.messaging.CompanyOutboxPublisher;
import com.searchjob.company.adapter.out.persistence.entity.AuditLog;
import com.searchjob.company.adapter.out.persistence.entity.Company;
import com.searchjob.company.adapter.out.persistence.repository.AuditLogRepository;
import com.searchjob.company.adapter.out.persistence.repository.CompanyRepository;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:company-moderation-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS company")
@AutoConfigureMockMvc
class CompanyModerationApiTests {
    private static final String SECRET = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";
    private static final Instant SUSPENDED_AT = Instant.parse("2026-01-01T00:00:00Z");
    private final UUID adminId = UUID.randomUUID();
    private final List<UUID> createdCompanies = new ArrayList<>();

    @Autowired private MockMvc mvc;
    @Autowired private CompanyRepository companies;
    @Autowired private JdbcTemplate jdbc;
    @MockitoSpyBean private AuditLogRepository auditLogs;
    @MockitoSpyBean private CompanyEventOutbox events;
    // Committed outbox rows must not be sent to a real Kafka broker by the scheduler.
    @MockitoBean private CompanyOutboxPublisher publisher;

    // Deliberately no test-level @Transactional: assertions read the committed result
    // of the HTTP request, including rollback after history or outbox failures.
    @AfterEach
    void cleanUp() {
        for (UUID id : createdCompanies) {
            jdbc.update("DELETE FROM company.audit_logs WHERE resource_type = 'COMPANY' AND resource_id = ?", id.toString());
            jdbc.update("DELETE FROM company.outbox WHERE aggregate_id = ?", id.toString());
            companies.deleteById(id);
        }
    }

    @Test
    void adminSuspendsAndRestoresWithCommittedHistoryAndEvents() throws Exception {
        Company original = createCompany(false);
        UUID id = original.getId();

        request(id, "suspend", "{\"reason\":\"  Policy violation  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.data.suspendedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.verificationStatus").value("VERIFIED"));

        Company suspended = companies.findById(id).orElseThrow();
        assertThat(suspended.getStatus()).isEqualTo(CompanyStatus.SUSPENDED);
        assertThat(suspended.getSuspendedReason()).isEqualTo("Policy violation");
        assertThat(suspended.getSuspendedBy()).isEqualTo(adminId);
        assertThat(suspended.getSuspendedAt()).isNotNull();
        assertHistory(id, "SUSPEND", "Policy violation", "ACTIVE", "SUSPENDED");
        request(id, "suspend", "{\"reason\":\"Policy violation\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("COMPANY_ALREADY_SUSPENDED"));
        assertThat(history(id)).hasSize(1);

        request(id, "restore", "{\"reason\":\"  Issue resolved  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.suspendedAt").isEmpty())
                .andExpect(jsonPath("$.data.verificationStatus").value("VERIFIED"));

        Company restored = companies.findById(id).orElseThrow();
        assertThat(restored.getStatus()).isEqualTo(CompanyStatus.ACTIVE);
        assertThat(restored.getSuspendedReason()).isNull();
        assertThat(restored.getSuspendedBy()).isNull();
        assertThat(restored.getSuspendedAt()).isNull();
        assertHistory(id, "RESTORE", "Issue resolved", "SUSPENDED", "ACTIVE");
        request(id, "restore", "{\"reason\":\"Issue resolved\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("COMPANY_NOT_SUSPENDED"));
        assertThat(history(id)).hasSize(2);
        assertThat(jdbc.queryForList("SELECT event_type FROM company.outbox WHERE aggregate_id = ?", String.class, id.toString()))
                .containsExactlyInAnyOrder("company.suspended", "company.restored");
    }

    @ParameterizedTest
    @CsvSource({"suspend,5", "suspend,500", "restore,5", "restore,500"})
    void acceptsReasonLengthBoundariesAfterTrimming(String action, int length) throws Exception {
        Company original = createCompany(action.equals("restore"));
        String reason = "x".repeat(length);
        request(original.getId(), action, "{\"reason\":\"  " + reason + "  \"}")
                .andExpect(status().isOk());
        assertHistory(original.getId(), action.equals("suspend") ? "SUSPEND" : "RESTORE", reason,
                action.equals("suspend") ? "ACTIVE" : "SUSPENDED",
                action.equals("suspend") ? "SUSPENDED" : "ACTIVE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"suspend", "restore"})
    void rejectsUnauthenticatedAndNonAdminRequestsWithoutWrites(String action) throws Exception {
        Company original = createCompany(action.equals("restore"));
        String path = path(original.getId(), action);
        mvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Valid reason\"}"))
                .andExpect(status().isUnauthorized());
        for (String role : List.of("RECRUITER", "CANDIDATE")) {
            mvc.perform(patch(path).header("Authorization", token(UUID.randomUUID(), role))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Valid reason\"}"))
                    .andExpect(status().isForbidden());
        }
        assertUnchanged(original);
    }

    @ParameterizedTest
    @ValueSource(strings = {"suspend", "restore"})
    void rejectsInvalidReasonsAndMalformedRequestsWithoutWrites(String action) throws Exception {
        Company original = createCompany(action.equals("restore"));
        for (String body : List.of("{}", "{\"reason\":null}", "{\"reason\":\"\"}",
                "{\"reason\":\"     \"}", "{\"reason\":\"abc\"}", "{\"reason\":\"  abc  \"}",
                "{\"reason\":\"" + "x".repeat(501) + "\"}", "{")) {
            request(original.getId(), action, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        }
        mvc.perform(patch(path(original.getId(), action)).header("Authorization", token(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/admin/companies/not-a-uuid/" + action)
                        .header("Authorization", token(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Valid reason\"}"))
                .andExpect(status().isBadRequest());
        assertUnchanged(original);
    }

    @ParameterizedTest
    @ValueSource(strings = {"suspend", "restore"})
    void rejectsMissingCompany(String action) throws Exception {
        request(UUID.randomUUID(), action, "{\"reason\":\"Valid reason\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMPANY_NOT_FOUND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"suspend", "restore"})
    void rejectsInvalidCurrentStateWithoutHistoryOrEvents(String action) throws Exception {
        Company original = createCompany(action.equals("suspend"));
        request(original.getId(), action, "{\"reason\":\"Valid reason\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(action.equals("suspend")
                        ? "COMPANY_ALREADY_SUSPENDED" : "COMPANY_NOT_SUSPENDED"));
        assertUnchanged(original);
    }

    @ParameterizedTest
    @ValueSource(strings = {"suspend", "restore"})
    void rollsBackCompanyWhenHistoryCannotBeSaved(String action) throws Exception {
        Company original = createCompany(action.equals("restore"));
        doThrow(new IllegalStateException("Audit storage unavailable"))
                .when(auditLogs).save(any(AuditLog.class));

        request(original.getId(), action, "{\"reason\":\"Valid reason\"}")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
        assertUnchanged(original);
    }

    @ParameterizedTest
    @ValueSource(strings = {"suspend", "restore"})
    void rollsBackCompanyAndHistoryWhenOutboxCannotBeSaved(String action) throws Exception {
        Company original = createCompany(action.equals("restore"));
        if (action.equals("suspend")) {
            doThrow(new IllegalStateException("Outbox storage unavailable"))
                    .when(events).recordSuspension(any(com.searchjob.company.domain.model.Company.class));
        } else {
            doThrow(new IllegalStateException("Outbox storage unavailable"))
                    .when(events).recordRestoration(any(com.searchjob.company.domain.model.Company.class));
        }

        request(original.getId(), action, "{\"reason\":\"Valid reason\"}")
                .andExpect(status().isInternalServerError());
        assertUnchanged(original);
    }

    private Company createCompany(boolean suspended) {
        Company company = new Company();
        company.setUserId(UUID.randomUUID());
        company.setName("Moderation test company");
        company.setDescription("Company for administrator moderation tests");
        company.setTaxCode(UUID.randomUUID().toString());
        company.setVerificationStatus(VerificationStatus.VERIFIED);
        if (suspended) {
            company.setStatus(CompanyStatus.SUSPENDED);
            company.setSuspendedAt(SUSPENDED_AT);
            company.setSuspendedBy(adminId);
            company.setSuspendedReason("Original suspension reason");
        }
        Company saved = companies.saveAndFlush(company);
        createdCompanies.add(saved.getId());
        return saved;
    }

    private void assertUnchanged(Company original) {
        Company actual = companies.findById(original.getId()).orElseThrow();
        assertThat(actual.getStatus()).isEqualTo(original.getStatus());
        assertThat(actual.getSuspendedAt()).isEqualTo(original.getSuspendedAt());
        assertThat(actual.getSuspendedBy()).isEqualTo(original.getSuspendedBy());
        assertThat(actual.getSuspendedReason()).isEqualTo(original.getSuspendedReason());
        assertThat(actual.getVerificationStatus()).isEqualTo(original.getVerificationStatus());
        assertThat(actual.getVersion()).isEqualTo(original.getVersion());
        assertThat(history(original.getId())).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM company.outbox WHERE aggregate_id = ?",
                Long.class, original.getId().toString())).isZero();
    }

    private void assertHistory(UUID id, String action, String reason, String before, String after) {
        AuditLog log = history(id).stream().filter(item -> item.getAction().equals(action)).findFirst().orElseThrow();
        assertThat(log.getActorId()).isEqualTo(adminId);
        assertThat(log.getActorRole()).isEqualTo("ROLE_ADMIN");
        assertThat(log.getDescription()).isEqualTo(reason);
        assertThat(log.getOldValue()).isEqualTo(before);
        assertThat(log.getNewValue()).isEqualTo(after);
        assertThat(log.getCreatedAt()).isNotNull();
        assertThat(log.getUserAgent()).isEqualTo("CompanyModerationApiTests");
        assertThat(log.getIpAddress()).isNotBlank();
    }

    private List<AuditLog> history(UUID id) {
        return auditLogs.findAll().stream()
                .filter(log -> log.getResourceType().equals("COMPANY") && log.getResourceId().equals(id.toString()))
                .toList();
    }

    private ResultActions request(UUID id, String action, String body) throws Exception {
        return mvc.perform(patch(path(id, action)).header("Authorization", token(adminId, "ADMIN"))
                .header("User-Agent", "CompanyModerationApiTests")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String path(UUID id, String action) {
        return "/api/v1/admin/companies/" + id + "/" + action;
    }

    private String token(UUID id, String role) {
        return "Bearer " + Jwts.builder().subject(id.toString()).claim("roles", List.of(role))
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET))).compact();
    }
}
