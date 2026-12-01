package com.searchjob.jobpostingservice.infrastructure.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
@Table(name = "user_visibility", schema = "jobs")
public class UserVisibility {
    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private boolean locked;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
