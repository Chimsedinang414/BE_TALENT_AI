package com.searchjob.company.domain.model;

import java.time.Instant;
import java.util.UUID;

public class UserReport {
    private UUID id;
    private UUID reporterUserId;
    private ReportTargetType targetType;
    private String targetId;
    private String targetTitle;
    private ReportReason reason;
    private String description;
    private String evidenceUrl;
    private ReportStatus status = ReportStatus.PENDING;
    private String adminNote;
    private UUID resolvedBy;
    private Instant resolvedAt;
    private Instant createdAt;
    private Instant updatedAt;
    private String jobSnapshot;
    private String moderatedJobSnapshot;
    private ReportJobAction action;
    private String actionReason;
    private UUID actionBy;
    private UUID moderationLogId;
    private Instant actionAt;

    public String getJobSnapshot() { return jobSnapshot; }
    public void setJobSnapshot(String value) { jobSnapshot = value; }
    public String getModeratedJobSnapshot() { return moderatedJobSnapshot; }
    public void setModeratedJobSnapshot(String value) { moderatedJobSnapshot = value; }
    public ReportJobAction getAction() { return action; }
    public void setAction(ReportJobAction value) { action = value; }
    public String getActionReason() { return actionReason; }
    public void setActionReason(String value) { actionReason = value; }
    public UUID getActionBy() { return actionBy; }
    public void setActionBy(UUID value) { actionBy = value; }
    public UUID getModerationLogId() { return moderationLogId; }
    public void setModerationLogId(UUID value) { moderationLogId = value; }
    public Instant getActionAt() { return actionAt; }
    public void setActionAt(Instant value) { actionAt = value; }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getReporterUserId() { return reporterUserId; }
    public void setReporterUserId(UUID reporterUserId) { this.reporterUserId = reporterUserId; }

    public ReportTargetType getTargetType() { return targetType; }
    public void setTargetType(ReportTargetType targetType) { this.targetType = targetType; }

    public String getTargetId() { return targetId; }
    public void setTargetId(String targetId) { this.targetId = targetId; }

    public String getTargetTitle() { return targetTitle; }
    public void setTargetTitle(String targetTitle) { this.targetTitle = targetTitle; }

    public ReportReason getReason() { return reason; }
    public void setReason(ReportReason reason) { this.reason = reason; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getEvidenceUrl() { return evidenceUrl; }
    public void setEvidenceUrl(String evidenceUrl) { this.evidenceUrl = evidenceUrl; }

    public ReportStatus getStatus() { return status; }
    public void setStatus(ReportStatus status) { this.status = status; }

    public String getAdminNote() { return adminNote; }
    public void setAdminNote(String adminNote) { this.adminNote = adminNote; }

    public UUID getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(UUID resolvedBy) { this.resolvedBy = resolvedBy; }

    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
