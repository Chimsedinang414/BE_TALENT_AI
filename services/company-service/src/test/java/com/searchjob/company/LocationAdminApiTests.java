package com.searchjob.company;

import com.jayway.jsonpath.JsonPath;
import com.searchjob.company.adapter.out.persistence.entity.Company;
import com.searchjob.company.adapter.out.persistence.entity.Location;
import com.searchjob.company.adapter.out.persistence.repository.AuditLogRepository;
import com.searchjob.company.adapter.out.persistence.repository.CompanyRepository;
import com.searchjob.company.adapter.out.persistence.repository.LocationRepository;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.domain.model.CompanyStatus;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:location-admin-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS company")
@AutoConfigureMockMvc
class LocationAdminApiTests {
    private static final String BASE = "/api/v1/admin/locations";
    private static final String SECRET = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";
    private final UUID adminId = UUID.randomUUID();
    @Autowired MockMvc mvc;
    @Autowired LocationRepository locations;
    @Autowired CompanyRepository companies;
    @Autowired AuditLogRepository auditLogs;
    @MockitoSpyBean AuditLogWriter auditWriter;

    // Real request transactions verify that data and history commit or roll back together.
    @AfterEach
    void cleanup() {
        companies.deleteAll();
        auditLogs.deleteAll();
        locations.deleteAll();
    }

    @Test
    void crudNormalizesValuesAndRecordsHistory() throws Exception {
        long id = create("  Da Nang  ", "  Central  ");
        mvc.perform(get(BASE + "/" + id).header("Authorization", token("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("Da Nang"))
                .andExpect(jsonPath("$.data.region").value("Central"));
        for (String path : List.of(BASE, "/api/v1/locations")) {
            mvc.perform(get(path).header("Authorization", token("ADMIN")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(id));
        }
        mvc.perform(put(BASE + "/" + id).header("Authorization", token("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(body("  Hue  ", "  ")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("Hue"))
                .andExpect(jsonPath("$.data.region").isEmpty());
        mvc.perform(get(BASE + "/" + id + "/usage").header("Authorization", token("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.locationId").value(id))
                .andExpect(jsonPath("$.data.inUse").value(false))
                .andExpect(jsonPath("$.data.companyCount").value(0));
        mvc.perform(delete(BASE + "/" + id).header("Authorization", token("ADMIN")))
                .andExpect(status().isOk());
        assertThat(locations.existsById(id)).isFalse();
        var history = auditLogs.findAll();
        assertThat(history).extracting(log -> log.getAction())
                .containsExactlyInAnyOrder("CREATE_LOCATION", "UPDATE_LOCATION", "DELETE_LOCATION");
        assertThat(history).allSatisfy(log -> {
            assertThat(log.getActorId()).isEqualTo(adminId);
            assertThat(log.getResourceType()).isEqualTo("LOCATION");
            assertThat(log.getResourceId()).isEqualTo(Long.toString(id));
        });
        var update = history.stream().filter(log -> log.getAction().equals("UPDATE_LOCATION")).findFirst().orElseThrow();
        assertThat(update.getOldValue()).contains("Da Nang");
        assertThat(update.getNewValue()).contains("Hue");
    }

    @Test
    void rejectsDuplicateNamesOnCreateAndUpdateButAllowsUnchangedName() throws Exception {
        long first = create("Da Nang", null);
        long second = create("Hue", null);
        mvc.perform(post(BASE).header("Authorization", token("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(body("  dA nAnG  ", null)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("LOCATION_ALREADY_EXISTS"));
        mvc.perform(put(BASE + "/" + second).header("Authorization", token("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(body("da nang", null)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("LOCATION_ALREADY_EXISTS"));
        mvc.perform(put(BASE + "/" + first).header("Authorization", token("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(body("  Da Nang  ", "Central")))
                .andExpect(status().isOk());
        assertThat(locations.findById(second).orElseThrow().getName()).isEqualTo("Hue");
    }

    @Test
    void usageCountsCurrentReferencesIncludingSuspendedCompaniesAndDeleteRechecksUsage() throws Exception {
        long id = create("Da Nang", null);
        long otherId = create("Hue", null);
        Company active = company(id, CompanyStatus.ACTIVE);
        Company suspended = company(id, CompanyStatus.SUSPENDED);
        company(otherId, CompanyStatus.ACTIVE);
        mvc.perform(get(BASE + "/" + id + "/usage").header("Authorization", token("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.inUse").value(true))
                .andExpect(jsonPath("$.data.companyCount").value(2));
        mvc.perform(delete(BASE + "/" + id).header("Authorization", token("ADMIN")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("LOCATION_IN_USE"));
        active.setLocation(locations.findById(otherId).orElseThrow());
        companies.saveAndFlush(active);
        mvc.perform(get(BASE + "/" + id + "/usage").header("Authorization", token("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.companyCount").value(1));
        // The remaining suspended company still blocks deletion.
        mvc.perform(delete(BASE + "/" + id).header("Authorization", token("ADMIN")))
                .andExpect(status().isConflict());
        suspended.setLocation(null);
        companies.saveAndFlush(suspended);
        mvc.perform(delete(BASE + "/" + id).header("Authorization", token("ADMIN")))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({"GET,''", "GET,/1", "GET,/1/usage", "POST,''", "PUT,/1", "DELETE,/1"})
    void everyAdminEndpointRequiresAdmin(String method, String suffix) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), BASE + suffix)
                        .contentType(MediaType.APPLICATION_JSON).content(body("Da Nang", null)))
                .andExpect(status().isUnauthorized());
        for (String role : List.of("RECRUITER", "CANDIDATE")) {
            mvc.perform(request(HttpMethod.valueOf(method), BASE + suffix).header("Authorization", token(role))
                            .contentType(MediaType.APPLICATION_JSON).content(body("Da Nang", null)))
                    .andExpect(status().isForbidden());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"name\":null}", "{\"name\":\"   \"}", "{\"name\":\"\\t\\n\"}"})
    void rejectsMissingOrBlankNames(String payload) throws Exception {
        assertInvalidOnCreateAndUpdate(payload);
    }

    @Test
    void rejectsOversizedFieldsAndAllowsDocumentedMaximums() throws Exception {
        assertInvalidOnCreateAndUpdate(body("x".repeat(256), null));
        assertInvalidOnCreateAndUpdate(body("Valid", "x".repeat(101)));
        create("x".repeat(255), "x".repeat(100));
    }

    @ParameterizedTest
    @CsvSource({"GET,''", "GET,/usage", "PUT,''", "DELETE,''"})
    void rejectsMissingAndInvalidIds(String method, String suffix) throws Exception {
        for (String id : List.of("0", "-1", "bad", "9223372036854775807")) {
            mvc.perform(request(HttpMethod.valueOf(method), BASE + "/" + id + suffix)
                            .header("Authorization", token("ADMIN"))
                            .contentType(MediaType.APPLICATION_JSON).content(body("Valid", null)))
                    .andExpect(status().is(id.equals("9223372036854775807") ? 404 : 400));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"CREATE", "UPDATE", "DELETE"})
    void rollsBackMutationWhenAuditFails(String operation) throws Exception {
        long id = create("Original", "Central");
        doThrow(new IllegalStateException("Audit unavailable")).when(auditWriter)
                .record(any(), anyString(), eq(operation + "_LOCATION"), anyString(), anyString(),
                        anyString(), any(), any(), any());
        String method = switch (operation) { case "CREATE" -> "POST"; case "UPDATE" -> "PUT"; default -> "DELETE"; };
        mvc.perform(request(HttpMethod.valueOf(method), BASE + (operation.equals("CREATE") ? "" : "/" + id))
                        .header("Authorization", token("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(body("Changed", null)))
                .andExpect(status().isInternalServerError());
        assertThat(locations.count()).isEqualTo(1);
        assertThat(locations.findById(id).orElseThrow().getName()).isEqualTo("Original");
        assertThat(auditLogs.count()).isEqualTo(1);
    }

    private void assertInvalidOnCreateAndUpdate(String payload) throws Exception {
        long id = create("Valid-" + UUID.randomUUID(), null);
        for (String method : List.of("POST", "PUT")) {
            mvc.perform(request(HttpMethod.valueOf(method), BASE + (method.equals("POST") ? "" : "/" + id))
                            .header("Authorization", token("ADMIN"))
                            .contentType(MediaType.APPLICATION_JSON).content(payload))
                    .andExpect(status().isBadRequest());
        }
    }

    private long create(String name, String region) throws Exception {
        String result = mvc.perform(post(BASE).header("Authorization", token("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(body(name, region)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(result, "$.data.id")).longValue();
    }

    private Company company(long locationId, CompanyStatus status) {
        Company company = new Company();
        company.setName("Company " + UUID.randomUUID());
        company.setUserId(UUID.randomUUID());
        company.setTaxCode(UUID.randomUUID().toString());
        company.setDescription("Location usage test");
        company.setStatus(status);
        company.setLocation(locations.findById(locationId).orElseThrow());
        return companies.saveAndFlush(company);
    }

    private String body(String name, String region) {
        return "{\"name\":\"" + name + "\",\"region\":" + (region == null ? "null" : "\"" + region + "\"") + "}";
    }

    private String token(String role) {
        return "Bearer " + Jwts.builder().subject(adminId.toString()).claim("roles", List.of(role))
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET))).compact();
    }
}
