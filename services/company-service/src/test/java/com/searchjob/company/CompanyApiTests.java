package com.searchjob.company;

import com.jayway.jsonpath.JsonPath;
import com.searchjob.company.entity.Industry;
import com.searchjob.company.entity.Location;
import com.searchjob.company.repository.CompanyRepository;
import com.searchjob.company.repository.IndustryRepository;
import com.searchjob.company.repository.LocationRepository;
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
    void verificationRequiresSubmissionAndAdminAndResetsOnLegalIdentityChange() throws Exception {
        String recruiter = token(UUID.randomUUID(), "RECRUITER");
        String id = create(recruiter, "TAX-VERIFY");
        String path = "/api/v1/admin/companies/" + id + "/verification";
        String admin = token(UUID.randomUUID(), "ADMIN");
        mvc.perform(patch(path).header("Authorization", recruiter)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"VERIFIED\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch(path).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"VERIFIED\"}"))
                .andExpect(status().isConflict());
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
        mvc.perform(post(OWN + "/verification").header("Authorization", recruiter))
                .andExpect(status().isOk());
        mvc.perform(patch(path).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"VERIFIED\"}"))
                .andExpect(status().isOk());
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
