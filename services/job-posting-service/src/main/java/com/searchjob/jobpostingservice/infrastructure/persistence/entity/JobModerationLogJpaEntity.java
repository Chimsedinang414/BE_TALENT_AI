package com.searchjob.jobpostingservice.infrastructure.persistence.entity;

import com.searchjob.jobpostingservice.domain.model.JobModerationAction;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "job_moderation_logs", schema = "jobs")
public class JobModerationLogJpaEntity {

    @Id
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(name = "job_post_id", nullable = false, updatable = false)
    private UUID jobPostId;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private UUID actorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 50)
    private JobModerationAction action;

    @Column(nullable = false, updatable = false, length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "old_status", nullable = false, updatable = false, length = 30)
    private PostStatus oldStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, updatable = false, length = 30)
    private PostStatus newStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "report_id", updatable = false, unique = true)
    private UUID reportId;

    @Column(name = "job_snapshot", updatable = false, columnDefinition = "text")
    private String jobSnapshot;
}
