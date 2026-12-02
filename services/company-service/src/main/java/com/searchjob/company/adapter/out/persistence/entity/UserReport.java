package com.searchjob.company.adapter.out.persistence.entity;

import com.searchjob.company.domain.model.ReportReason;
import com.searchjob.company.domain.model.ReportStatus;
import com.searchjob.company.domain.model.ReportTargetType;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "user_reports", schema = "company", indexes = {
        @Index(name = "idx_user_reports_reporter", columnList = "reporter_user_id"),
        @Index(name = "idx_user_reports_target", columnList = "target_type, target_id"),
        @Index(name = "idx_user_reports_status", columnList = "status"),
        @Index(name = "idx_user_reports_created_at", columnList = "created_at")
})
public class UserReport {

    @Column(name = "job_snapshot", columnDefinition = "text", updatable = false)
    private String jobSnapshot;

    @Column(name = "moderated_job_snapshot", columnDefinition = "text")
    private String moderatedJobSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "moderation_action", length = 30)
    private com.searchjob.company.domain.model.ReportJobAction action;

    @Column(name = "action_reason", length = 500)
    private String actionReason;

    @Column(name = "action_by")
    private UUID actionBy;

    @Column(name = "moderation_log_id")
    private UUID moderationLogId;

    @Column(name = "action_at")
    private Instant actionAt;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "reporter_user_id", nullable = false)
    private UUID reporterUserId;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 30)
    private ReportTargetType targetType;

    @NotBlank
    @Size(max = 255)
    @Column(name = "target_id", nullable = false, length = 255)
    private String targetId;

    @Size(max = 255)
    @Column(name = "target_title", length = 255)
    private String targetTitle;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private ReportReason reason;

    @NotBlank
    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Size(max = 2048)
    @Column(name = "evidence_url", length = 2048)
    private String evidenceUrl;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ReportStatus status = ReportStatus.PENDING;

    @Column(name = "admin_note", columnDefinition = "text")
    private String adminNote;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
