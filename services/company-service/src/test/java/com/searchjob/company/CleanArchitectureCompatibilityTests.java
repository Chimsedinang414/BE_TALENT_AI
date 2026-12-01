package com.searchjob.company;

import com.searchjob.company.adapter.out.persistence.entity.Company;
import com.searchjob.company.adapter.out.persistence.repository.CompanyRepository;
import com.searchjob.company.application.port.out.CompanyEvents;
import com.searchjob.company.application.port.in.CompanyCommandUseCase;
import com.searchjob.company.application.dto.request.CompanyUpsertRequest;
import com.searchjob.company.domain.model.VerificationStatus;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CleanArchitectureCompatibilityTests {
    private static final String SECRET = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";
    @Autowired MockMvc mvc;
    @Autowired CompanyRepository entities;
    @Autowired com.searchjob.company.application.port.out.CompanyCommandStore companies;
    @Autowired CompanyCommandUseCase companyUseCase;
    @MockitoBean CompanyEvents events;
    private UUID companyId;
    private String name;

    @BeforeEach
    void createCompany() {
        var company = new Company();
        company.setUserId(UUID.randomUUID());
        name = "Compatibility-" + UUID.randomUUID();
        company.setName(name);
        company.setDescription("Architecture compatibility");
        company.setTaxCode(UUID.randomUUID().toString());
        company.setVerificationStatus(VerificationStatus.PENDING);
        companyId = entities.saveAndFlush(company).getId();
    }

    @AfterEach
    void cleanup() {
        entities.deleteById(companyId);
    }

    @Test
    void verificationRollsBackWhenOutboxWriteFails() throws Exception {
        doThrow(new IllegalStateException("Outbox unavailable")).when(events).recordVerification(any());
        mvc.perform(patch("/api/v1/admin/companies/" + companyId + "/verification")
                        .header("Authorization", adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"VERIFIED\"}"))
                .andExpect(status().isInternalServerError());
        assertEquals(VerificationStatus.PENDING, entities.findById(companyId).orElseThrow().getVerificationStatus());
        verify(events).recordVerification(any());
    }

    @Test
    void detachedDomainModelsPreserveOptimisticLockingAndTimestamps() {
        var stale = companies.findById(companyId).orElseThrow();
        var current = companies.findById(companyId).orElseThrow();
        current.setDescription("First update");
        var saved = companies.saveAndFlush(current);
        assertEquals(stale.getCreatedAt(), saved.getCreatedAt());
        assertEquals(stale.getVersion() + 1, saved.getVersion());
        stale.setDescription("Stale update");
        assertThrows(OptimisticLockingFailureException.class, () -> companies.saveAndFlush(stale));
        assertEquals("First update", entities.findById(companyId).orElseThrow().getDescription());
    }

    @Test
    void preservesPublicAndAdminPaginationFormats() throws Exception {
        mvc.perform(get("/api/v1/companies").param("name", name).param("page", "0").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(companyId.toString()))
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.pageable.pageNumber").value(0))
                .andExpect(jsonPath("$.sort.sorted").value(true))
                .andExpect(jsonPath("$.data").doesNotExist());
        mvc.perform(get("/api/v1/admin/companies").header("Authorization", adminToken())
                        .param("page", "0").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.content").isArray())
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(1))
                .andExpect(jsonPath("$.data.number").doesNotExist());
    }

    @Test
    void sqlReadAdapterReflectsCommittedCompanyDetails() throws Exception {
        mvc.perform(get("/api/v1/companies").param("name", name))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].description").value("Architecture compatibility"));
        var company = entities.findById(companyId).orElseThrow();
        companyUseCase.upsert(company.getUserId(), new CompanyUpsertRequest(name, "Updated description",
                company.getTaxCode(), null, null, null, null, null, null, null, null));
        mvc.perform(get("/api/v1/companies").param("name", name))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].description").value("Updated description"));
    }

    private String adminToken() {
        return "Bearer " + Jwts.builder().subject(UUID.randomUUID().toString()).claim("roles", List.of("ADMIN"))
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET))).compact();
    }
}
