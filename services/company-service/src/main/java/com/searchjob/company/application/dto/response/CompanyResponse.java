package com.searchjob.company.application.dto.response;

import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import java.time.Instant;
import java.util.UUID;

public record CompanyResponse(
        UUID id, String name, VerificationStatus verificationStatus,
        CompanyStatus status, Instant suspendedAt,
        String logoUrl, String coverImageUrl, String description, String taxCode,
        String website, Integer companySize, Integer foundedYear,
        String contactEmail, String contactPhone, String address,
        LocationResponse location, IndustryResponse industry,
        Instant createdAt, Instant updatedAt, Long version
) {
    public CompanyResponse(
            UUID id, String name, VerificationStatus verificationStatus,
            String logoUrl, String coverImageUrl, String description, String taxCode,
            String website, Integer companySize, Integer foundedYear,
            String contactEmail, String contactPhone, String address,
            LocationResponse location, IndustryResponse industry,
            Instant createdAt, Instant updatedAt, Long version) {
        this(id, name, verificationStatus, CompanyStatus.ACTIVE, null,
                logoUrl, coverImageUrl, description, taxCode, website, companySize, foundedYear,
                contactEmail, contactPhone, address, location, industry, createdAt, updatedAt, version);
    }
}
