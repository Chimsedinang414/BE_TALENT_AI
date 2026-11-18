package com.searchjob.application.dto;

import com.searchjob.application.entity.*;
import org.springframework.data.domain.Page;
import java.time.Instant;
import java.util.*;

public final class Responses {
    private Responses() {}
    public record Envelope<T>(boolean success, T data) {
        public static <T> Envelope<T> of(T data) { return new Envelope<>(true, data); }
    }
    public record PageData<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
        public static <T> PageData<T> from(Page<T> page) {
            return new PageData<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
        }
    }
    public record ApplicationView(UUID id, UUID jobId, UUID companyId, UUID applicantId, UUID resumeId,
            String resumeFileName, String resumeContentType, long resumeSizeBytes, int resumeVersion,
            Map<String, Object> jobSnapshot, Map<String, Object> applicantSnapshot, String coverLetter,
            ApplicationStatus status, Instant createdAt, Instant updatedAt, long version) {
        public static ApplicationView from(JobApplication a) {
            return new ApplicationView(a.getId(), a.getJobId(), a.getCompanyId(), a.getApplicantId(), a.getResumeId(),
                    a.getResumeFileName(), a.getResumeContentType(), a.getResumeSizeBytes(), a.getResumeVersion(),
                    a.getJobSnapshot(), a.getApplicantSnapshot(), a.getCoverLetter(), a.getStatus(), a.getCreatedAt(), a.getUpdatedAt(), a.getVersion());
        }
    }
    public record History(UUID id, String previousStatus, String newStatus, UUID changedBy, String note,
                          Instant createdAt, long applicationVersion) {}
    public record Download(String url, Instant expiresAt) {}
}
