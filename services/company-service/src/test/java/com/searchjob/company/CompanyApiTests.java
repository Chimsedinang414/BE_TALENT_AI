package com.searchjob.company;

import com.jayway.jsonpath.JsonPath;
import com.searchjob.company.adapter.out.persistence.entity.Industry;
import com.searchjob.company.adapter.out.persistence.entity.Location;
import com.searchjob.company.adapter.out.persistence.repository.CompanyRepository;
import com.searchjob.company.adapter.out.persistence.repository.IndustryRepository;
import com.searchjob.company.adapter.out.persistence.repository.LocationRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CompanyApiTests {
    private static final String OWN = "/api/v1/recruiter/company";
    private static final String SECRET = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";

    @Autowired private MockMvc mvc;
    @Autowired private CompanyRepository companies;
    @Autowired private IndustryRepository industries;
    @Autowired private LocationRepository locations;

    @Test
    void allowsAnonymousCompanySearchWithFilters() throws Exception {
        mvc.perform(get("/api/v1/companies")
                        .param("name", "Example")
                        .param("industryId", "1")
                        .param("locationId", "1")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void publicEndpointsAllowAnonymousFrontendRequests() throws Exception {
        for (String path : List.of("/api/v1/companies", "/api/v1/industries",
                "/api/v1/locations", "/health", "/ready")) {
            mvc.perform(get(path).header("Origin", "http://localhost:5173"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        }
        // A public detail endpoint reaches the controller without authentication.
        mvc.perform(get("/api/v1/companies/" + UUID.randomUUID())
                        .header("Origin", "http://localhost:3000"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMPANY_NOT_FOUND"))
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
    }

    @Test
    void frontendPreflightsDoNotRequireJwtOnPublicRecruiterOrAdminEndpoints() throws Exception {
        String[][] endpoints = {
                {"/api/v1/companies", "GET"},
                {"/api/v1/companies/" + UUID.randomUUID(), "GET"},
                {"/api/v1/industries", "GET"},
                {"/api/v1/locations", "GET"},
                {OWN, "GET"}, {OWN, "PUT"},
                {OWN + "/logo", "POST"}, {OWN + "/cover", "POST"},
                {OWN + "/verification", "POST"},
                {"/api/v1/admin/companies", "GET"},
                {"/api/v1/admin/companies/" + UUID.randomUUID() + "/verification", "PATCH"}
        };
        for (String origin : List.of("http://localhost:3000", "http://localhost:5173",
                "http://127.0.0.1:3000", "http://127.0.0.1:5173")) {
            for (String[] endpoint : endpoints) {
                mvc.perform(options(endpoint[0]).header("Origin", origin)
                                .header("Access-Control-Request-Method", endpoint[1])
                                .header("Access-Control-Request-Headers", "authorization,content-type,x-correlation-id"))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Access-Control-Allow-Origin", origin))
                        .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
            }
        }
    }

    @Test
    void corsRetainsAuthenticationRoleChecksAndRejectsUnlistedOrigins() throws Exception {
        String origin = "http://localhost:5173";
        mvc.perform(get(OWN).header("Origin", origin))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Access-Control-Allow-Origin", origin));
        mvc.perform(get(OWN).header("Origin", origin)
                        .header("Authorization", token(UUID.randomUUID(), "CANDIDATE")))
                .andExpect(status().isForbidden())
                .andExpect(header().string("Access-Control-Allow-Origin", origin));
        mvc.perform(get("/api/v1/admin/companies").header("Origin", origin)
                        .header("Authorization", token(UUID.randomUUID(), "RECRUITER")))
                .andExpect(status().isForbidden())
                .andExpect(header().string("Access-Control-Allow-Origin", origin));
        mvc.perform(get(OWN).header("Origin", origin).header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Access-Control-Allow-Origin", origin));
        mvc.perform(options(OWN).header("Origin", "https://unlisted.example")
                        .header("Access-Control-Request-Method", "PUT"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void authorizedFrontendCanUpdateCompanyAndAdminCanListCompanies() throws Exception {
        mvc.perform(put(OWN).header("Origin", "http://localhost:5173")
                        .header("Authorization", token(UUID.randomUUID(), "RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-CORS")))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        mvc.perform(get("/api/v1/admin/companies").header("Origin", "http://localhost:3000")
                        .header("Authorization", token(UUID.randomUUID(), "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
    }

    @Test
    void requiresAuthenticationAndRecruiterRole() throws Exception {
        mvc.perform(get(OWN)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mvc.perform(get(OWN).header("Authorization", token(UUID.randomUUID(), "CANDIDATE")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void rejectsInvalidExpiredAndRefreshTokens() throws Exception {
        mvc.perform(get(OWN).header("Authorization", "Bearer broken"))
                .andExpect(status().isUnauthorized());
        String expired = Jwts.builder().subject(UUID.randomUUID().toString())
                .claim("roles", List.of("RECRUITER"))
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET))).compact();
        mvc.perform(get(OWN).header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
        String refresh = Jwts.builder().subject(UUID.randomUUID().toString())
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET))).compact();
        mvc.perform(get(OWN).header("Authorization", "Bearer " + refresh))
                .andExpect(status().isUnauthorized());
        String wrongSignature = Jwts.builder().subject(UUID.randomUUID().toString())
                .claim("roles", List.of("RECRUITER"))
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(new byte[32])).compact();
        mvc.perform(get(OWN).header("Authorization", "Bearer " + wrongSignature))
                .andExpect(status().isUnauthorized());
        String missingSubject = Jwts.builder().claim("roles", List.of("RECRUITER"))
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET))).compact();
        mvc.perform(get(OWN).header("Authorization", "Bearer " + missingSubject))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void upsertsOwnProfileAndExposesPublicDto() throws Exception {
        UUID owner = UUID.randomUUID();
        String authorization = token(owner, "RECRUITER");
        String id = create(authorization, "TAX-API-001");
        mvc.perform(put(OWN).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-API-001")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(id));
        assertEquals(1, companies.count());
        mvc.perform(get(OWN).header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("Talent AI"));
        mvc.perform(get("/api/v1/companies/" + id))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.userId").doesNotExist())
                .andExpect(jsonPath("$.data.verificationStatus").value("UNVERIFIED"))
                .andExpect(jsonPath("$.data.createdAt").isString());
        mvc.perform(get(OWN).header("Authorization", token(UUID.randomUUID(), "RECRUITER")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("COMPANY_NOT_FOUND"));
    }

    @Test
    void rejectsDuplicateTaxCodeAcrossOwners() throws Exception {
        create(token(UUID.randomUUID(), "RECRUITER"), "TAX-DUP");
        mvc.perform(put(OWN).header("Authorization", token(UUID.randomUUID(), "RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-DUP")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("TAX_CODE_ALREADY_EXISTS"));
    }

    @Test
    void validatesInputAndUnknownReferences() throws Exception {
        String authorization = token(UUID.randomUUID(), "RECRUITER");
        mvc.perform(put(OWN).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.fieldErrors").isArray());
        mvc.perform(put(OWN).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-INVALID")
                                .replace("\"companySize\":50", "\"companySize\":-1")))
                .andExpect(status().isBadRequest());
        mvc.perform(put(OWN).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-FUTURE")
                                .replace("\"foundedYear\":2020", "\"foundedYear\":9999")))
                .andExpect(status().isBadRequest());
        mvc.perform(put(OWN).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-LOC")
                                .replace("\"locationId\":null", "\"locationId\":999999")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("LOCATION_NOT_FOUND"));
        mvc.perform(put(OWN).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-IND")
                                .replace("\"industryId\":null", "\"industryId\":999999")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("INDUSTRY_NOT_FOUND"));
        assertEquals(0, companies.count());
    }

    @Test
    void mapsLookupDataAndClearsOptionalFieldsOnPut() throws Exception {
        Industry industry = new Industry();
        industry.setName("Software");
        industries.saveAndFlush(industry);
        Location location = new Location();
        location.setName("Da Nang");
        locations.saveAndFlush(location);
        mvc.perform(get("/api/v1/industries")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Software"));
        mvc.perform(get("/api/v1/locations")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Da Nang"));

        String authorization = token(UUID.randomUUID(), "RECRUITER");
        String body = profile("TAX-LOOKUP").replace("\"locationId\":null", "\"locationId\":" + location.getId())
                .replace("\"industryId\":null", "\"industryId\":" + industry.getId());
        mvc.perform(put(OWN).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.location.name").value("Da Nang"))
                .andExpect(jsonPath("$.data.industry.name").value("Software"));
        mvc.perform(put(OWN).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-LOOKUP")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.location").isEmpty())
                .andExpect(jsonPath("$.data.industry").isEmpty());
        assertEquals(1, locations.count());
        assertEquals(1, industries.count());
    }

    @Test
    void verificationSupportsFlexibleAdminDecisionsIdempotencyAndResetsOnLegalIdentityChange() throws Exception {
        String recruiter = token(UUID.randomUUID(), "RECRUITER");
        String id = create(recruiter, "TAX-VERIFY");
        String path = "/api/v1/admin/companies/" + id + "/verification";
        String admin = token(UUID.randomUUID(), "ADMIN");
        mvc.perform(patch(path).header("Authorization", recruiter)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"VERIFIED\"}"))
                .andExpect(status().isForbidden());
        // Admin can reject or verify even before recruiter explicitly submits verification.
        mvc.perform(patch(path).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"REJECTED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationStatus").value("REJECTED"));
        mvc.perform(post(OWN + "/verification").header("Authorization", recruiter))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationStatus").value("PENDING"));
        mvc.perform(post(OWN + "/verification").header("Authorization", recruiter))
                .andExpect(status().isConflict());
        mvc.perform(patch(path).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PENDING\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch(path).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"VERIFIED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationStatus").value("VERIFIED"));
        // Repeating the same admin verification decision is idempotent.
        mvc.perform(patch(path).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"VERIFIED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationStatus").value("VERIFIED"));
        // Updating non-identity fields preserves the original verification.
        mvc.perform(put(OWN).header("Authorization", recruiter)
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-VERIFY")
                                .replace("Company description", "Updated description")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationStatus").value("VERIFIED"));
        mvc.perform(put(OWN).header("Authorization", recruiter)
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-VERIFY")
                                .replace(" Talent AI ", "New Company Name")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationStatus").value("UNVERIFIED"));
        // Restoring the old name does not automatically restore verification.
        mvc.perform(put(OWN).header("Authorization", recruiter)
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-VERIFY")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationStatus").value("UNVERIFIED"));
        // Admin can directly verify an UNVERIFIED company as well.
        mvc.perform(patch(path).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"VERIFIED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationStatus").value("VERIFIED"));
        mvc.perform(put(OWN).header("Authorization", recruiter)
                        .contentType(MediaType.APPLICATION_JSON).content(profile("TAX-VERIFY-NEW")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationStatus").value("UNVERIFIED"));
    }

    @Test
    void handlesMalformedRequestsMissingCompaniesAndHealthChecks() throws Exception {
        mvc.perform(get("/api/v1/companies/not-a-uuid")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        mvc.perform(get("/api/v1/companies/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(put(OWN).header("Authorization", token(UUID.randomUUID(), "RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/ready")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void adminListsPendingProfilesWithValidatedPagination() throws Exception {
        String recruiter = token(UUID.randomUUID(), "RECRUITER");
        create(recruiter, "TAX-PAGE");
        mvc.perform(post(OWN + "/verification").header("Authorization", recruiter))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/companies").header("Authorization", recruiter))
                .andExpect(status().isForbidden());
        String admin = token(UUID.randomUUID(), "ADMIN");
        mvc.perform(get("/api/v1/admin/companies").header("Authorization", admin)
                        .param("verificationStatus", "PENDING").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].verificationStatus").value("PENDING"));
        mvc.perform(get("/api/v1/admin/companies").header("Authorization", admin).param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    private String create(String authorization, String taxCode) throws Exception {
        String response = mvc.perform(put(OWN).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(profile(taxCode)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.data.id");
    }

    private String profile(String taxCode) {
        return """
                {"name":" Talent AI ","description":"Company description","taxCode":"%s",
                 "website":"https://example.com","companySize":50,"foundedYear":2020,
                 "locationId":null,"industryId":null}
                """.formatted(taxCode);
    }

    private String token(UUID userId, String role) {
        return "Bearer " + Jwts.builder().subject(userId.toString()).claim("roles", List.of(role))
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET))).compact();
    }
}
