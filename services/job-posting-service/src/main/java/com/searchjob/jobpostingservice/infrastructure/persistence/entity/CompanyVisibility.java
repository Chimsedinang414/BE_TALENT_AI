package com.searchjob.jobpostingservice.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;
import java.util.UUID;

@Entity
@Getter
@Setter
@Table(name = "company_visibility", schema = "jobs")
public class CompanyVisibility {
    @Id
    private UUID companyId;
    @Column(nullable = false)
    private boolean eligible;
    @Column(name = "company_status", nullable = false, length = 30)
    private String companyStatus = "ACTIVE";
    @Column(nullable = false)
    private Instant checkedAt;
}
