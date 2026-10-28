package com.searchjob.company.dto.response;

import com.searchjob.company.entity.VerificationStatus;
import java.time.Instant;
import java.util.UUID;

public record CompanyResponse(
        UUID id, String name, VerificationStatus verificationStatus,
        String logoUrl, String coverImageUrl, String description, String taxCode,
        String website, Integer companySize, Integer foundedYear,
        String contactEmail, String contactPhone, String address,
        LocationResponse location, IndustryResponse industry,
        Instant createdAt, Instant updatedAt, Long version
) {}
