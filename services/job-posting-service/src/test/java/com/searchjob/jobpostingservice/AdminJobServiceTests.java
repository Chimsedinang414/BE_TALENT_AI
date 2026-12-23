package com.searchjob.jobpostingservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.AdminJobCommandStore;
import com.searchjob.jobpostingservice.application.port.JobPostingQuotaPort;
import com.searchjob.jobpostingservice.application.port.JobModerationLogStore;
import com.searchjob.jobpostingservice.application.result.AdminJobDetailResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.service.AdminJobService;
import com.searchjob.jobpostingservice.domain.model.JobModerationAction;
import com.searchjob.jobpostingservice.domain.model.JobModerationLog;
import com.searchjob.jobpostingservice.domain.model.JobPost;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AdminJobServiceTests {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

    private InMemoryAdminJobStore jobStore;
    private InMemoryModerationLogStore logStore;
    private JobPostingQuotaPort postingQuota;
    private AdminJobService service;

    private UUID adminId;
    private UUID companyId;
    private UUID jobId;

    @BeforeEach
    void setUp() {
        jobStore = new InMemoryAdminJobStore();
        logStore = new InMemoryModerationLogStore();
        postingQuota = org.mockito.Mockito.mock(JobPostingQuotaPort.class);
        service = new AdminJobService(jobStore, logStore, postingQuota, Clock.fixed(NOW, ZoneOffset.UTC));

        adminId = UUID.randomUUID();
        companyId = UUID.randomUUID();
        jobId = UUID.randomUUID();

        JobPost job = new JobPost();
        job.setJobPostId(jobId);
        job.setCompanyId(companyId);
        job.setTitle("Senior Java Engineer");
        job.setDescription("Spring Boot microservices");
        job.setStatus(PostStatus.PENDING_REVIEW);
        job.setDeadline(NOW.plusSeconds(86400));
        job.setCreatedBy(UUID.randomUUID());
        job.setCreatedAt(NOW.minusSeconds(3600));
        job.setUpdatedAt(NOW.minusSeconds(3600));
        job.setVersion(0L);
        jobStore.saveAndFlush(job);
    }

    @Test
    void approveAndRejectOnlyWorkOnPendingReviewJobs() {
        AdminJobDetailResponse approved = service.approveJob(jobId, adminId, "Đạt tiêu chuẩn");
        assertThat(approved.status()).isEqualTo(PostStatus.ACTIVE);
        assertThat(approved.reviewedBy()).isEqualTo(adminId);
        assertThat(approved.moderationNote()).isEqualTo("Đạt tiêu chuẩn");
        assertThat(approved.publishedAt()).isEqualTo(NOW);
        org.mockito.Mockito.verify(postingQuota).consumePost(jobStore.byId.get(jobId).getCreatedBy(), jobId);

        // Cannot reject an already ACTIVE job
        assertThatThrownBy(() -> service.rejectJob(jobId, adminId, "Late reject"))
                .isInstanceOf(JobException.class)
                .extracting(e -> ((JobException) e).getCode())
                .isEqualTo("INVALID_JOB_TRANSITION");

        assertThat(logStore.logs).hasSize(1);
        assertThat(logStore.logs.getFirst().action()).isEqualTo(JobModerationAction.APPROVE);
    }

    @Test
    void rejectRequiresReasonAndRecordsModerationHistory() {
        AdminJobDetailResponse rejected = service.rejectJob(jobId, adminId, "Thiếu mô tả quyền lợi");

        assertThat(rejected.status()).isEqualTo(PostStatus.REJECTED);
        assertThat(rejected.moderationNote()).isEqualTo("Thiếu mô tả quyền lợi");
        assertThat(logStore.logs.getFirst().action()).isEqualTo(JobModerationAction.REJECT);
        org.mockito.Mockito.verifyNoInteractions(postingQuota);
    }

    @Test
    void hideUnhideAndSoftDeletePreserveEvidenceAndHistory() {
        service.approveJob(jobId, adminId, null);

        AdminJobDetailResponse hidden = service.hideJob(jobId, adminId, "Tin có dấu hiệu vi phạm");
        assertThat(hidden.status()).isEqualTo(PostStatus.HIDDEN);
        assertThat(hidden.hiddenReason()).isEqualTo("Tin có dấu hiệu vi phạm");
        assertThat(hidden.hiddenBy()).isEqualTo(adminId);

        assertThatThrownBy(() -> service.hideJob(jobId, adminId, "Hide again"))
                .isInstanceOf(JobException.class)
                .extracting(e -> ((JobException) e).getCode())
                .isEqualTo("JOB_ALREADY_HIDDEN");

        AdminJobDetailResponse unhidden = service.unhideJob(jobId, adminId, "Đã chỉnh sửa hợp lệ");
        assertThat(unhidden.status()).isEqualTo(PostStatus.PAUSED);
        assertThat(unhidden.hiddenAt()).isNull();
        assertThat(unhidden.hiddenReason()).isNull();

        AdminJobDetailResponse deleted = service.softDeleteJob(jobId, adminId, "Xóa tin vi phạm bản quyền");
        assertThat(deleted.isDeleted()).isTrue();
        assertThat(deleted.deletedBy()).isEqualTo(adminId);
        assertThat(deleted.deleteReason()).isEqualTo("Xóa tin vi phạm bản quyền");

        PageResponse<JobModerationLog> history = service.getJobHistory(jobId, 0, 20);
        assertThat(history.items()).hasSize(4);
    }

    static class InMemoryAdminJobStore implements AdminJobCommandStore {
        final Map<UUID, JobPost> byId = new HashMap<>();

        @Override
        public PageResponse<JobPost> searchAdmin(String q, UUID companyId, PostStatus status, boolean includeDeleted,
                                                 int page, int size, String sortField, boolean ascending) {
            List<JobPost> items = byId.values().stream()
                    .filter(j -> includeDeleted || !j.isDeleted())
                    .filter(j -> companyId == null || companyId.equals(j.getCompanyId()))
                    .filter(j -> status == null || status == j.getStatus())
                    .toList();
            return new PageResponse<>(items, page, size, items.size(), 1);
        }

        @Override
        public Optional<JobPost> findById(UUID id) {
            return Optional.ofNullable(byId.get(id));
        }

        @Override
        public JobPost saveAndFlush(JobPost job) {
            byId.put(job.getJobPostId(), job);
            return job;
        }
    }

    static class InMemoryModerationLogStore implements JobModerationLogStore {
        final List<JobModerationLog> logs = new ArrayList<>();

        @Override
        public Optional<JobModerationLog> findByReportId(UUID reportId) {
            return logs.stream().filter(log -> reportId.equals(log.reportId())).findFirst();
        }

        @Override
        public JobModerationLog save(JobModerationLog log) {
            logs.add(log);
            return log;
        }

        @Override
        public PageResponse<JobModerationLog> findByJobPostId(UUID jobPostId, int page, int size) {
            List<JobModerationLog> items = logs.stream()
                    .filter(l -> l.jobPostId().equals(jobPostId))
                    .toList();
            return new PageResponse<>(items, page, size, items.size(), 1);
        }
    }
}
