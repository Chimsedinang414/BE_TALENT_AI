package com.searchjob.company;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.adapter.out.persistence.repository.UserReportRepository;
import com.searchjob.company.application.port.out.*;
import com.searchjob.company.domain.exception.*;
import com.searchjob.company.domain.model.*;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;

@SpringBootTest
@AutoConfigureMockMvc
class ReportModerationApiTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserReportRepository reports;
    @MockitoBean ReportedJobGateway jobs;
    @MockitoBean AuditLogWriter audit;
    UUID userId = UUID.randomUUID(), adminId = UUID.randomUUID(), jobId = UUID.randomUUID();
    static final String EVIDENCE = "{\"title\":\"Original posting\",\"description\":\"Pay a deposit\"}";

    String auth(UUID id, String role) {
        return "Bearer " + Jwts.builder().subject(id.toString()).claim("roles", List.of(role))
                .expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(
                        "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg=="))).compact();
    }
    UUID create() throws Exception {
        when(jobs.snapshot(jobId)).thenReturn(new ReportedJobGateway.Snapshot(jobId, "Original posting", EVIDENCE));
        String json = mvc.perform(post("/api/v1/reports/jobs").header("Authorization", auth(userId, "CANDIDATE"))
                .contentType(APPLICATION_JSON).content(mapper.writeValueAsString(Map.of("targetId", jobId,
                        "targetTitle", "Client title is untrusted", "reason", "HATE_SPEECH", "description", "Hateful posting"))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.targetTitle").value("Original posting"))
                .andExpect(jsonPath("$.data.jobSnapshot").value(EVIDENCE)).andReturn().getResponse().getContentAsString();
        return UUID.fromString(mapper.readTree(json).path("data").path("id").asText());
    }
    String decision(String action) throws Exception {
        return mapper.writeValueAsString(Map.of("status", "RESOLVED", "action", action,
                "reason", "Confirmed fraudulent posting", "adminNote", "Reviewed evidence"));
    }
    org.springframework.test.web.servlet.ResultActions resolve(UUID id, String body) throws Exception {
        return mvc.perform(patch("/api/v1/admin/reports/" + id).header("Authorization", auth(adminId, "ADMIN"))
                .contentType(APPLICATION_JSON).content(body));
    }
    ReportedJobGateway.Receipt receipt(UUID id, ReportJobAction action) {
        return new ReportedJobGateway.Receipt(UUID.randomUUID(), jobId, id, adminId, action,
                "Confirmed fraudulent posting", Instant.now(), "{\"title\":\"Content at moderation\"}");
    }

    @Test void savesEvidenceAndOnlyResolvesAfterConfirmedAction() throws Exception {
        UUID id = create();
        var receipt = receipt(id, ReportJobAction.SOFT_DELETE);
        when(jobs.moderate(jobId, id, adminId, ReportJobAction.SOFT_DELETE, receipt.reason())).thenReturn(receipt);
        resolve(id, decision("SOFT_DELETE")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.moderationLogId").value(receipt.id().toString()))
                .andExpect(jsonPath("$.data.moderatedJobSnapshot").value(receipt.jobSnapshot()));
        var saved = reports.findById(id).orElseThrow();
        assertThat(saved.getJobSnapshot()).isEqualTo(EVIDENCE);
        assertThat(saved.getResolvedBy()).isEqualTo(adminId);
        assertThat(saved.getActionAt()).isNotNull();
        resolve(id, decision("SOFT_DELETE")).andExpect(status().isOk());
        verify(jobs, times(1)).moderate(jobId, id, adminId, ReportJobAction.SOFT_DELETE, receipt.reason());
        resolve(id, "{\"status\":\"DISMISSED\"}").andExpect(status().isConflict());
    }

    @Test void timeoutKeepsDurableDecisionAndRetryUsesSameAction() throws Exception {
        UUID id = create();
        var receipt = receipt(id, ReportJobAction.HIDE);
        when(jobs.moderate(jobId, id, adminId, ReportJobAction.HIDE, receipt.reason()))
                .thenThrow(new CompanyException(FailureType.SERVICE_UNAVAILABLE, "JOB_MODERATION_UNAVAILABLE", "Timeout"))
                .thenReturn(receipt);
        resolve(id, decision("HIDE")).andExpect(status().isServiceUnavailable());
        var saved = reports.findById(id).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(ReportStatus.INVESTIGATING);
        assertThat(saved.getAction()).isEqualTo(ReportJobAction.HIDE);
        assertThat(saved.getResolvedAt()).isNull();
        assertThat(saved.getModerationLogId()).isNull();
        resolve(id, decision("SOFT_DELETE")).andExpect(status().isConflict());
        resolve(id, "{\"status\":\"DISMISSED\"}").andExpect(status().isConflict());
        resolve(id, decision("HIDE")).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("RESOLVED"));
        verify(jobs, times(2)).moderate(jobId, id, adminId, ReportJobAction.HIDE, receipt.reason());
    }

    @Test void rejectsMissingActionAndInvalidTransitionsWithoutExecutingAnything() throws Exception {
        UUID id = create();
        resolve(id, "{\"status\":\"RESOLVED\"}").andExpect(status().isBadRequest());
        resolve(id, "{\"status\":\"PENDING\"}").andExpect(status().isBadRequest());
        resolve(id, "{\"status\":\"INVESTIGATING\",\"action\":\"HIDE\"}").andExpect(status().isBadRequest());
        resolve(id, "{\"status\":\"RESOLVED\",\"action\":\"HIDE\",\"reason\":\"  \"}").andExpect(status().isBadRequest());
        verify(jobs, never()).moderate(any(), any(), any(), any(), any());
        assertThat(reports.findById(id).orElseThrow().getStatus()).isEqualTo(ReportStatus.PENDING);
    }

    @Test void investigatingDoesNotSetCompletionAndBlocksDuplicateReport() throws Exception {
        UUID id = create();
        resolve(id, "{\"status\":\"INVESTIGATING\"}").andExpect(status().isOk());
        var saved = reports.findById(id).orElseThrow();
        assertThat(saved.getResolvedAt()).isNull();
        assertThat(saved.getResolvedBy()).isNull();
        mvc.perform(post("/api/v1/reports/jobs").header("Authorization", auth(userId, "CANDIDATE"))
                .contentType(APPLICATION_JSON).content(mapper.writeValueAsString(Map.of("targetId", jobId,
                        "reason", "FRAUD", "description", "Duplicate"))))
                .andExpect(status().isConflict());
        resolve(id, "{\"status\":\"DISMISSED\",\"adminNote\":\"No violation found\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DISMISSED"));
        verify(jobs, never()).moderate(any(), any(), any(), any(), any());
    }

    @Test void rejectsUnknownJobsAndRequiresAdmin() throws Exception {
        when(jobs.snapshot(jobId)).thenThrow(new CompanyException(FailureType.NOT_FOUND, "JOB_NOT_FOUND", "Missing"));
        mvc.perform(post("/api/v1/reports/jobs").header("Authorization", auth(userId, "CANDIDATE"))
                .contentType(APPLICATION_JSON).content(mapper.writeValueAsString(Map.of("targetId", jobId,
                        "reason", "FRAUD", "description", "Missing job")))).andExpect(status().isNotFound());
        mvc.perform(patch("/api/v1/admin/reports/" + UUID.randomUUID())
                .header("Authorization", auth(userId, "CANDIDATE")).contentType(APPLICATION_JSON).content(decision("HIDE")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/reports/jobs").contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test void finalAuditFailureRollsBackCompletionAndCanBeRetried() throws Exception {
        UUID id = create();
        var receipt = receipt(id, ReportJobAction.HIDE);
        when(jobs.moderate(jobId, id, adminId, ReportJobAction.HIDE, receipt.reason())).thenReturn(receipt);
        doThrow(new IllegalStateException("Audit unavailable")).doNothing().when(audit)
                .record(any(), any(), eq("RESOLVE_REPORT"), any(), any(), any(), any(), any(), any());
        resolve(id, decision("HIDE")).andExpect(status().isInternalServerError());
        var saved = reports.findById(id).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(ReportStatus.INVESTIGATING);
        assertThat(saved.getModerationLogId()).isNull();
        resolve(id, decision("HIDE")).andExpect(status().isOk());
        assertThat(reports.findById(id).orElseThrow().getModerationLogId()).isEqualTo(receipt.id());
    }

    @Test void mismatchedReceiptDoesNotCompleteReport() throws Exception {
        UUID id = create();
        var receipt = receipt(id, ReportJobAction.HIDE);
        when(jobs.moderate(jobId, id, adminId, ReportJobAction.HIDE, receipt.reason())).thenReturn(
                new ReportedJobGateway.Receipt(receipt.id(), jobId, UUID.randomUUID(), adminId,
                        ReportJobAction.HIDE, receipt.reason(), Instant.now(), EVIDENCE));
        resolve(id, decision("HIDE")).andExpect(status().isBadGateway());
        var saved = reports.findById(id).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(ReportStatus.INVESTIGATING);
        assertThat(saved.getResolvedAt()).isNull();
    }
}
