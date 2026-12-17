package com.searchjob.application.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.Objects;

/** Application aggregate, independent of persistence and transport frameworks. */
public class JobApplication {
    private UUID id;
    private UUID jobId;
    private UUID companyId;
    private UUID applicantId;
    // Event routing only. Do not expose the recruiter's identity in public job snapshots.
    private String notificationRecruiterId;

    public String getNotificationRecruiterId() { return notificationRecruiterId; }
    public void setNotificationRecruiterId(String id) { this.notificationRecruiterId = id; }
    private UUID resumeId;
    private String resumeObjectKey;
    private String resumeFileName;
    private String resumeContentType;
    private long resumeSizeBytes;
    private int resumeVersion;
    private Map<String, Object> jobSnapshot;
    private Map<String, Object> applicantSnapshot;
    private String coverLetter;
    private ApplicationStatus status;
    private Instant createdAt;
    private Instant updatedAt;
    private Long version;

    public void withdraw(Long expectedVersion, Instant now) {
        requireVersion(expectedVersion);
        if (!status.canWithdraw())
            throw new ApplicationException(ApplicationException.Kind.CONFLICT, "INVALID_TRANSITION", "This application cannot be withdrawn");
        status = ApplicationStatus.withdrawn;
        updatedAt = now;
    }

    public void transitionTo(ApplicationStatus next, Long expectedVersion, Instant now) {
        requireVersion(expectedVersion);
        if (!status.canTransitionTo(next))
            throw new ApplicationException(ApplicationException.Kind.CONFLICT, "INVALID_TRANSITION", "Invalid application status transition");
        status = next;
        updatedAt = now;
    }

    public void offerDirectly(Long expectedVersion, Instant now) {
        requireVersion(expectedVersion);
        if (status != ApplicationStatus.submitted && status != ApplicationStatus.reviewing
                && status != ApplicationStatus.shortlisted && status != ApplicationStatus.interview_scheduled)
            throw new ApplicationException(ApplicationException.Kind.CONFLICT, "INVALID_TRANSITION", "Only active applications can receive a direct offer");
        status = ApplicationStatus.offered;
        updatedAt = now;
    }

    private void requireVersion(Long expected) {
        if (!Objects.equals(version, expected))
            throw new ApplicationException(ApplicationException.Kind.CONFLICT, "STALE_VERSION", "Application changed; reload before retrying");
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getJobId() { return jobId; }
    public void setJobId(UUID jobId) { this.jobId = jobId; }
    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID companyId) { this.companyId = companyId; }
    public UUID getApplicantId() { return applicantId; }
    public void setApplicantId(UUID applicantId) { this.applicantId = applicantId; }
    public UUID getResumeId() { return resumeId; }
    public void setResumeId(UUID resumeId) { this.resumeId = resumeId; }
    public String getResumeObjectKey() { return resumeObjectKey; }
    public void setResumeObjectKey(String resumeObjectKey) { this.resumeObjectKey = resumeObjectKey; }
    public String getResumeFileName() { return resumeFileName; }
    public void setResumeFileName(String resumeFileName) { this.resumeFileName = resumeFileName; }
    public String getResumeContentType() { return resumeContentType; }
    public void setResumeContentType(String resumeContentType) { this.resumeContentType = resumeContentType; }
    public long getResumeSizeBytes() { return resumeSizeBytes; }
    public void setResumeSizeBytes(long resumeSizeBytes) { this.resumeSizeBytes = resumeSizeBytes; }
    public int getResumeVersion() { return resumeVersion; }
    public void setResumeVersion(int resumeVersion) { this.resumeVersion = resumeVersion; }
    public Map<String, Object> getJobSnapshot() { return jobSnapshot; }
    public void setJobSnapshot(Map<String, Object> jobSnapshot) { this.jobSnapshot = jobSnapshot; }
    public Map<String, Object> getApplicantSnapshot() { return applicantSnapshot; }
    public void setApplicantSnapshot(Map<String, Object> applicantSnapshot) { this.applicantSnapshot = applicantSnapshot; }
    public String getCoverLetter() { return coverLetter; }
    public void setCoverLetter(String coverLetter) { this.coverLetter = coverLetter; }
    public ApplicationStatus getStatus() { return status; }
    public void setStatus(ApplicationStatus status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
