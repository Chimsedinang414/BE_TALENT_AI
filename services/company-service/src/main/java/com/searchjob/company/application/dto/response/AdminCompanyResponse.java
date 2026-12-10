package com.searchjob.company.application.dto.response;

import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import java.time.Instant;
import java.util.UUID;

/** Admin-only company projection exposing ownerUserId for moderation and ban orchestration. */
public record AdminCompanyResponse(
        UUID id,
        UUID ownerUserId,
        String name,
        VerificationStatus verificationStatus,
        CompanyStatus status,
        Instant suspendedAt,
        String logoUrl,
        String coverImageUrl,
        String description,
        String taxCode,
        String website,
        Integer companySize,
        Integer foundedYear,
        String contactEmail,
        String contactPhone,
        String address,
        LocationResponse location,
        IndustryResponse industry,
        Instant createdAt,
        Instant updatedAt,
        Long version
) {
    public static AdminCompanyResponse from(CompanyResponse company, UUID ownerUserId) {
        return new AdminCompanyResponse(
                company.id(),
                ownerUserId,
                company.name(),
                company.verificationStatus(),
                company.status(),
                company.suspendedAt(),
                company.logoUrl(),
                company.coverImageUrl(),
                company.description(),
                company.taxCode(),
                company.website(),
                company.companySize(),
                company.foundedYear(),
                company.contactEmail(),
                company.contactPhone(),
                company.address(),
                company.location(),
                company.industry(),
                company.createdAt(),
                company.updatedAt(),
                company.version()
        );
    }
}
