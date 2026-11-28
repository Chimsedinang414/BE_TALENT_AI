package com.searchjob.application.usecase.model;

import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.domain.JobApplication;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

public final class UseCaseResults {
    private UseCaseResults() {}
    public record PageData<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
        public <R> PageData<R> map(Function<T, R> mapper) {
            return new PageData<>(items.stream().map(mapper).toList(), page, size, totalElements, totalPages);
        }
    }
    public record ApplicationData(UUID id, UUID jobId, UUID companyId, UUID applicantId, UUID resumeId,
            String resumeFileName, String resumeContentType, long resumeSizeBytes, int resumeVersion,
            Map<String, Object> jobSnapshot,
            Map<String, Object> applicantSnapshot, String coverLetter,
            ApplicationStatus status, Instant createdAt, Instant updatedAt, long version) {
        public static ApplicationData from(JobApplication a) {
            return new ApplicationData(a.getId(), a.getJobId(), a.getCompanyId(), a.getApplicantId(), a.getResumeId(),
                    a.getResumeFileName(), a.getResumeContentType(), a.getResumeSizeBytes(), a.getResumeVersion(),
                    a.getJobSnapshot(), a.getApplicantSnapshot(), a.getCoverLetter(), a.getStatus(), a.getCreatedAt(), a.getUpdatedAt(), a.getVersion());
        }
    }

    public record MatchingData(ApplicationData application, Download download) {}

    public record History(UUID id, String previousStatus, String newStatus, UUID changedBy, String note,
                          Instant createdAt, long applicationVersion) {}
    public record Download(String url, Instant expiresAt) {}
}
