package com.searchjob.company.adapter.out.persistence.entity;

import com.searchjob.company.domain.model.CompanyAssetKind;
import jakarta.persistence.*;
import jakarta.validation.constraints.*;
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
@Table(name = "company_assets", schema = "company", indexes = {
        @Index(name = "idx_company_assets_company_id", columnList = "company_id"),
        @Index(name = "idx_company_assets_company_name", columnList = "company_name")
})
public class CompanyAsset {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", foreignKey = @ForeignKey(name = "fk_company_assets_company"))
    private Company company;

    @NotBlank
    @Size(max = 255)
    @Column(name = "company_name", nullable = false, length = 255)
    private String companyName;

    @Enumerated(EnumType.STRING)
    @NotNull
    @Column(name = "asset_kind", nullable = false, length = 50)
    private CompanyAssetKind kind = CompanyAssetKind.LOGO;

    @NotBlank
    @Size(max = 20)
    @Column(name = "source_format", nullable = false, length = 20)
    private String sourceFormat;

    @NotBlank
    @Size(max = 100)
    @Column(name = "mime_type", nullable = false, length = 100)
    private String mimeType;

    @NotBlank
    @Size(max = 512)
    @Column(name = "original_filename", nullable = false, length = 512)
    private String originalFilename;

    @Size(max = 2048)
    @Column(name = "original_file_path", length = 2048)
    private String originalFilePath;

    @Size(max = 2048)
    @Column(name = "normalized_file_path", length = 2048)
    private String normalizedFilePath;

    @Size(max = 2048)
    @Column(name = "source_url", length = 2048)
    private String sourceUrl;

    @Size(max = 2048)
    @Column(name = "cloudinary_url", length = 2048)
    private String cloudinaryUrl;

    @Size(max = 512)
    @Column(name = "cloudinary_public_id", length = 512)
    private String cloudinaryPublicId;

    @Size(max = 100)
    @Column(length = 100)
    private String license;

    @NotBlank
    @Pattern(regexp = "[a-fA-F0-9]{64}")
    @Column(nullable = false, length = 64, unique = true)
    private String sha256;

    @PositiveOrZero
    @Column(name = "file_size_bytes", nullable = false)
    private long fileSizeBytes;

    @Positive
    @Column(name = "original_width")
    private Integer originalWidth;

    @Positive
    @Column(name = "original_height")
    private Integer originalHeight;

    @Positive
    @Column(name = "normalized_width")
    private Integer normalizedWidth;

    @Positive
    @Column(name = "normalized_height")
    private Integer normalizedHeight;

    @Column(name = "is_primary", nullable = false)
    private boolean primary = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
