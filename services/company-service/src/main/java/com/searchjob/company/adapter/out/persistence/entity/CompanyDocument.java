package com.searchjob.company.adapter.out.persistence.entity;

import com.searchjob.company.domain.model.CompanyDocumentType;
import com.searchjob.company.domain.model.DocumentVerificationStatus;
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

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "company_documents", schema = "company", indexes = {
        @Index(name = "idx_company_documents_company_id", columnList = "company_id"),
        @Index(name = "idx_company_documents_status", columnList = "status")
})
public class CompanyDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false, foreignKey = @ForeignKey(name = "fk_company_docs_company"))
    private Company company;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 50)
    private CompanyDocumentType documentType;

    @NotBlank
    @Size(max = 512)
    @Column(name = "file_name", nullable = false, length = 512)
    private String fileName;

    @NotBlank
    @Size(max = 2048)
    @Column(name = "file_url", nullable = false, length = 2048)
    private String fileUrl;

    @Column(name = "file_size")
    private Long fileSize;

    @Size(max = 100)
    @Column(name = "mime_type", length = 100)
    private String mimeType;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DocumentVerificationStatus status = DocumentVerificationStatus.PENDING;

    @Column(name = "rejection_reason", columnDefinition = "text")
    private String rejectionReason;

    @CreationTimestamp
    @Column(name = "uploaded_at", nullable = false, updatable = false)
    private Instant uploadedAt;

    @Column(name = "verified_at")
    private Instant verifiedAt;
}
