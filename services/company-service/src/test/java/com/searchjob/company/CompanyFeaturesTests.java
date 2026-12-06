package com.searchjob.company;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.adapter.in.web.dto.request.CreateReportRequest;
import com.searchjob.company.adapter.in.web.dto.request.IndustryUpsertRequest;
import com.searchjob.company.adapter.in.web.dto.request.ReportResolutionRequest;
import com.searchjob.company.domain.model.ReportReason;
import com.searchjob.company.domain.model.ReportStatus;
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

import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CompanyFeaturesTests {

    private static final String SECRET = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private com.searchjob.company.application.port.out.ReportedJobGateway jobs;

    private String token(UUID userId, String... roles) {
        var key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET));
        return Jwts.builder()
                .subject(userId.toString())
                .claim("roles", List.of(roles))
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600_000))
                .signWith(key)
                .compact();
    }

    @Test
    void testTaxLookupValidationAndFallback() throws Exception {
        // Invalid tax code format should return 400
        mvc.perform(get("/api/v1/tax-lookup/invalid-tax"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_TAX_CODE_FORMAT"));

        // Valid 10-digit tax code should return 200 with required fields
        mvc.perform(get("/api/v1/tax-lookup/0101234567"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.taxCode").value("0101234567"))
                .andExpect(jsonPath("$.data.name").isNotEmpty())
                .andExpect(jsonPath("$.data.address").isNotEmpty())
                .andExpect(jsonPath("$.data.taxDepartment").isNotEmpty())
                .andExpect(jsonPath("$.data.status").isNotEmpty())
                .andExpect(jsonPath("$.data.isActive").value(true));

        // Valid 13-digit branch tax code
        mvc.perform(get("/api/v1/tax-lookup/0101234567-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.taxCode").value("0101234567-001"))
                .andExpect(jsonPath("$.data.isBranch").value(true));

        // Tax industries endpoint
        mvc.perform(get("/api/v1/tax-lookup/0101234567/industries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());

        // Household business endpoint
        mvc.perform(get("/api/v1/tax-lookup/household-business/080066008592"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("080066008592"))
                .andExpect(jsonPath("$.data.name").isNotEmpty())
                .andExpect(jsonPath("$.data.ownerName").isNotEmpty());
    }

    @Test
    void testIndustryCrudAndCompanyCount() throws Exception {
        String adminToken = token(UUID.randomUUID(), "ROLE_ADMIN");

        // 1. Admin creates a new industry
        IndustryUpsertRequest createReq = new IndustryUpsertRequest("Trí tuệ nhân tạo (AI)", "Nghiên cứu và ứng dụng AI");
        String createJson = mvc.perform(post("/api/v1/admin/industries")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Trí tuệ nhân tạo (AI)"))
                .andExpect(jsonPath("$.data.companyCount").value(0))
                .andReturn().getResponse().getContentAsString();

        Number industryId = com.jayway.jsonpath.JsonPath.read(createJson, "$.data.id");

        // 2. Public get all industries
        mvc.perform(get("/api/v1/industries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());

        // 3. Admin update industry
        IndustryUpsertRequest updateReq = new IndustryUpsertRequest("Trí tuệ nhân tạo & Robotics", "AI, Deep Learning & Robotics");
        mvc.perform(put("/api/v1/admin/industries/" + industryId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Trí tuệ nhân tạo & Robotics"));

        // 4. Admin delete industry
        mvc.perform(delete("/api/v1/admin/industries/" + industryId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM company.outbox WHERE event_type='company.industry_deleted' AND aggregate_id=?",
                Integer.class, industryId.toString()));
    }

    @Test
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void testUserReportAndAdminResolution() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        String userToken = token(candidateId, "ROLE_CANDIDATE");
        String adminToken = token(adminId, "ROLE_ADMIN");
        UUID jobId = UUID.randomUUID();
        org.mockito.Mockito.when(jobs.snapshot(jobId)).thenReturn(
                new com.searchjob.company.application.port.out.ReportedJobGateway.Snapshot(jobId, "Tuyển dụng bẫy thu phí", "{\"title\":\"evidence\"}"));
        org.mockito.Mockito.when(jobs.moderate(org.mockito.ArgumentMatchers.eq(jobId), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(adminId), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> new com.searchjob.company.application.port.out.ReportedJobGateway.Receipt(
                        UUID.randomUUID(), jobId, invocation.getArgument(1), adminId,
                        invocation.getArgument(3), invocation.getArgument(4), java.time.Instant.now(), "{\"title\":\"evidence\"}"));

        // 1. Candidate reports a suspicious job
        CreateReportRequest reportReq = new CreateReportRequest(
                jobId.toString(),
                "Tuyển dụng bẫy thu phí",
                ReportReason.FRAUD,
                "Bắt nộp tiền cọc khi phỏng vấn",
                "https://example.com/evidence.png"
        );

        String responseJson = mvc.perform(post("/api/v1/reports/jobs")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reportReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.targetType").value("JOB"))
                .andExpect(jsonPath("$.data.reason").value("FRAUD"))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();

        String reportId = com.jayway.jsonpath.JsonPath.read(responseJson, "$.data.id");

        // 2. Candidate checks their submitted reports
        mvc.perform(get("/api/v1/reports/my")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isArray())
                .andExpect(jsonPath("$.data.content[0].targetId").value(jobId.toString()));

        // 3. Admin views and resolves the report
        ReportResolutionRequest resolveReq = new ReportResolutionRequest(ReportStatus.RESOLVED, "Đã xác minh và gỡ bỏ tin đăng",
                com.searchjob.company.domain.model.ReportJobAction.SOFT_DELETE, "Đã xác minh tin tuyển dụng lừa đảo");
        mvc.perform(patch("/api/v1/admin/reports/" + reportId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(resolveReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.adminNote").value("Đã xác minh và gỡ bỏ tin đăng"));

        // 4. Admin checks audit logs
        mvc.perform(get("/api/v1/admin/audit-logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isArray());
    }
}
