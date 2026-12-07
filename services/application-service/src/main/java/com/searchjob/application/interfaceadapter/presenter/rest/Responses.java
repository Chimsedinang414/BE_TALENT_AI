package com.searchjob.application.interfaceadapter.presenter.rest;

import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

public final class Responses {
    private Responses() {}
    public record Envelope<T>(boolean success, T data) {
        public static <T> Envelope<T> of(T data) { return new Envelope<>(true, data); }
    }
    public record PageData<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
    }
    public record ApplicationView(UUID id, UUID jobId, UUID companyId, UUID applicantId, UUID resumeId,
            String resumeFileName, String resumeContentType, long resumeSizeBytes, int resumeVersion,
            Map<String, Object> jobSnapshot,
            Map<String, Object> applicantSnapshot, String coverLetter,
            ApplicationStatus status, Instant createdAt, Instant updatedAt, long version) {
        public static ApplicationView from(ApplicationData a) {
            return new ApplicationView(a.id(), a.jobId(), a.companyId(), a.applicantId(), a.resumeId(),
                    a.resumeFileName(), a.resumeContentType(), a.resumeSizeBytes(), a.resumeVersion(),
                    a.jobSnapshot(), applicantSnapshot(a), a.coverLetter(), a.status(), a.createdAt(), a.updatedAt(), a.version());
        }
        private static Map<String, Object> applicantSnapshot(ApplicationData a) {
            var snapshot = new LinkedHashMap<>(a.applicantSnapshot());
            // Older applications have no captured details. Never substitute the current profile.
            snapshot.putIfAbsent("avatarUrl", null);
            for (String section : List.of("educations", "experiences", "certificates"))
                snapshot.putIfAbsent(section, List.of());
            return snapshot;
        }
    }
    public record History(UUID id, String previousStatus, String newStatus, UUID changedBy, String note,
                          Instant createdAt, long applicationVersion) {}
    public record Download(String url, Instant expiresAt) {}
    public record RecruiterSummary(long totalApplications, long reviewing, long hired, long rejected) {}
    public record ApplicationCountBucket(LocalDate date, long count) {}
    public record RecruiterTrends(String period, String interval, String timezone, Instant from, Instant to,
                                  long totalApplications, List<ApplicationCountBucket> buckets) {}
}
