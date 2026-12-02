package com.searchjob.jobpostingservice;

import com.searchjob.jobpostingservice.application.port.JobModerationLogStore;
import com.searchjob.jobpostingservice.application.usecase.ReportJobUseCase;
import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.*;
import com.searchjob.jobpostingservice.presentation.rest.controller.InternalReportJobController;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:report-jobs;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS jobs",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.flyway.enabled=false", "spring.cache.type=none",
        "jobs.grpc.enabled=false", "jobs.scheduling-enabled=false", "jobs.cqrs.read-store=postgres",
        "jobs.cqrs.consumer-enabled=false", "spring.kafka.listener.auto-startup=false", "jobs.auth-events-consumer-enabled=false",
        "jwt.secret=report-job-api-test-secret-at-least-32-bytes", "jobs.reports.service-token=test-service-token"})
@AutoConfigureMockMvc
class ReportJobApiTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JobPostRepository jobs;
    @Autowired JobModerationLogJpaRepository logs;
    @Autowired ReportJobUseCase useCase;
    @MockitoSpyBean JobModerationLogStore logStore;
    UUID jobId, reportId = UUID.randomUUID(), actorId = UUID.randomUUID();
    String path() { return "/api/v1/internal/report-jobs/" + jobId; }

    @BeforeEach void createJob() {
        var job = new com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost();
        job.setCompanyId(UUID.randomUUID());
        job.setCreatedBy(UUID.randomUUID());
        job.setTitle("Original posting");
        job.setDescription("Pay a deposit before interview");
        job.setRequirements("Some requirements");
        job.setBenefits("Some benefits");
        job.setStatus(PostStatus.ACTIVE);
        job.setDeadline(Instant.now().plusSeconds(86400));
        job.setModerationNote("Private admin notes");
        jobId = jobs.saveAndFlush(job).getJobPostId();
    }
    String decision(String action) {
        return mapper.writeValueAsString(Map.of("reportId", reportId, "actorId", actorId,
                "action", action, "reason", "Confirmed fraudulent posting"));
    }
    org.springframework.test.web.servlet.ResultActions moderate(String action) throws Exception {
        return mvc.perform(post(path() + "/moderate").header("X-Report-Service-Token", "test-service-token")
                .contentType(APPLICATION_JSON).content(decision(action)));
    }

    @Test void serviceCredentialIsRequiredAndBlankConfigurationFailsClosed() throws Exception {
        mvc.perform(get(path() + "/snapshot")).andExpect(status().isUnauthorized());
        mvc.perform(post(path() + "/moderate").header("X-Report-Service-Token", "wrong")
                .contentType(APPLICATION_JSON).content(decision("HIDE"))).andExpect(status().isUnauthorized());
        assertThatThrownBy(() -> new InternalReportJobController(useCase, "").snapshot(jobId, ""))
                .isInstanceOf(com.searchjob.jobpostingservice.application.exception.JobException.class);
    }

    @Test void snapshotContainsPostingContentWithoutPrivateAdminNotes() throws Exception {
        String json = mvc.perform(get(path() + "/snapshot").header("X-Report-Service-Token", "test-service-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Original posting"))
                .andReturn().getResponse().getContentAsString();
        var snapshot = mapper.readTree(mapper.readTree(json).path("content").asText());
        assertThat(snapshot.path("description").asText()).isEqualTo("Pay a deposit before interview");
        assertThat(snapshot.has("moderationNote")).isFalse();
        assertThat(snapshot.path("capturedAt").asText()).isNotBlank();
    }

    @Test void hidingLinksReportAndExactRetryReturnsSameReceipt() throws Exception {
        String first = moderate("HIDE").andExpect(status().isOk())
                .andExpect(jsonPath("$.reportId").value(reportId.toString()))
                .andExpect(jsonPath("$.newStatus").value("HIDDEN"))
                .andReturn().getResponse().getContentAsString();
        String second = moderate("HIDE").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(mapper.readTree(second).path("id")).isEqualTo(mapper.readTree(first).path("id"));
        assertThat(logs.findByJobPostId(jobId, org.springframework.data.domain.Pageable.unpaged()).getTotalElements()).isEqualTo(1);
        var job = jobs.findById(jobId).orElseThrow();
        assertThat(job.getStatus()).isEqualTo(PostStatus.HIDDEN);
        assertThat(job.getHiddenBy()).isEqualTo(actorId);
        assertThat(job.getHiddenReason()).isEqualTo("Confirmed fraudulent posting");
        moderate("SOFT_DELETE").andExpect(status().isConflict());
        mvc.perform(get("/api/v1/jobs/" + jobId)).andExpect(status().isNotFound());
    }

    @Test void softDeletionKeepsOriginalContentAndImmutableModerationSnapshot() throws Exception {
        moderate("SOFT_DELETE").andExpect(status().isOk());
        var job = jobs.findById(jobId).orElseThrow();
        assertThat(job.isDeleted()).isTrue();
        assertThat(job.getDescription()).isEqualTo("Pay a deposit before interview");
        assertThat(job.getDeletedBy()).isEqualTo(actorId);
        assertThat(job.getDeletedAt()).isNotNull();
        var receipt = logs.findByReportId(reportId).orElseThrow();
        assertThat(mapper.readTree(receipt.getJobSnapshot()).path("description").asText()).isEqualTo(job.getDescription());
        job.setDescription("Later database edit");
        jobs.saveAndFlush(job);
        assertThat(logs.findByReportId(reportId).orElseThrow().getJobSnapshot()).isEqualTo(receipt.getJobSnapshot());
        moderate("SOFT_DELETE").andExpect(status().isOk());
        mvc.perform(get("/api/v1/jobs/" + jobId)).andExpect(status().isNotFound());
    }

    @Test void logFailureRollsBackJobMutation() {
        doThrow(new IllegalStateException("Log database unavailable")).when(logStore).save(any());
        assertThatThrownBy(() -> useCase.moderate(jobId, reportId, actorId, JobModerationAction.SOFT_DELETE,
                "Confirmed fraudulent posting")).isInstanceOf(IllegalStateException.class);
        assertThat(jobs.findById(jobId).orElseThrow().isDeleted()).isFalse();
        assertThat(logs.findByReportId(reportId)).isEmpty();
    }

    @Test void reportsForMissingOrUnpublishedJobsAreRejected() throws Exception {
        var job = jobs.findById(jobId).orElseThrow();
        job.setStatus(PostStatus.DRAFT);
        jobs.saveAndFlush(job);
        mvc.perform(get(path() + "/snapshot").header("X-Report-Service-Token", "test-service-token"))
                .andExpect(status().isNotFound());
        jobId = UUID.randomUUID();
        moderate("HIDE").andExpect(status().isNotFound());
    }

    @Test void concurrentRetriesCreateOneReceipt() throws Exception {
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<UUID> task = () -> {
                start.await();
                return useCase.moderate(jobId, reportId, actorId, JobModerationAction.HIDE,
                        "Confirmed fraudulent posting").id();
            };
            var first = pool.submit(task);
            var second = pool.submit(task);
            start.countDown();
            assertThat(first.get(10, java.util.concurrent.TimeUnit.SECONDS))
                    .isEqualTo(second.get(10, java.util.concurrent.TimeUnit.SECONDS));
        }
        assertThat(logs.findByJobPostId(jobId, org.springframework.data.domain.Pageable.unpaged()).getTotalElements()).isEqualTo(1);
    }

    @Test void separateReportsAgainstAlreadyHiddenOrDeletedJobStillGetLinkedReceipts() throws Exception {
        moderate("HIDE").andExpect(status().isOk());
        reportId = UUID.randomUUID();
        moderate("HIDE").andExpect(status().isOk()).andExpect(jsonPath("$.reportId").value(reportId.toString()));
        reportId = UUID.randomUUID();
        moderate("SOFT_DELETE").andExpect(status().isOk());
        reportId = UUID.randomUUID();
        moderate("HIDE").andExpect(status().isOk());
        assertThat(jobs.findById(jobId).orElseThrow().isDeleted()).isTrue();
        assertThat(logs.findByJobPostId(jobId, org.springframework.data.domain.Pageable.unpaged()).getTotalElements()).isEqualTo(4);
    }
}
