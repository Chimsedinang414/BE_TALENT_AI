package com.searchjob.company.adapter.out.persistence.entity;

import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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
@Table(name = "companies", schema = "company", indexes = {
        @Index(name = "idx_companies_user_id", columnList = "user_id", unique = true),
        @Index(name = "idx_companies_location_id", columnList = "location_id"),
        @Index(name = "idx_companies_industry_id", columnList = "industry_id")
})
public class Company {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Version
    @Column(nullable = false)
    private Long version;

    @NotBlank
    @Size(max = 255)
    @Column(name = "company_name", nullable = false, length = 255)
    private String name;

    // Reference to auth-service; deliberately not a cross-service JPA association.
    @NotNull
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 20)
    private VerificationStatus verificationStatus = VerificationStatus.UNVERIFIED;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private CompanyStatus status = CompanyStatus.ACTIVE;

    @Column(name = "suspended_at")
    private Instant suspendedAt;

    @Size(max = 500)
    @Column(name = "suspended_reason", length = 500)
    private String suspendedReason;

    @Column(name = "suspended_by")
    private UUID suspendedBy;

    @Size(max = 2048)
    @Column(name = "logo_url", length = 2048)
    private String logoUrl;

    @Size(max = 2048)
    @Column(name = "cover_image_url", length = 2048)
    private String coverImageUrl;

    @Column(name = "logo_public_id", length = 512)
    private String logoPublicId;

    @Column(name = "cover_image_public_id", length = 512)
    private String coverImagePublicId;

    @NotBlank
    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @NotBlank
    @Size(max = 50)
    @Column(name = "tax_code", nullable = false, unique = true, length = 50)
    private String taxCode;

    @Size(max = 2048)
    @Column(length = 2048)
    private String website;

    // Actual employee count, rather than a size range.
    @Positive
    @Column(name = "company_size")
    private Integer companySize;

    @Min(1)
    @Column(name = "founded_year")
    private Integer foundedYear;

    @Email
    @Size(max = 255)
    @Column(name = "contact_email", length = 255)
    private String contactEmail;

    @Size(max = 30)
    @Column(name = "contact_phone", length = 30)
    private String contactPhone;

    @Size(max = 500)
    @Column(length = 500)
    private String address;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_id", foreignKey = @ForeignKey(name = "fk_companies_location"))
    private Location location;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "industry_id", foreignKey = @ForeignKey(name = "fk_companies_industry"))
    private Industry industry;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
