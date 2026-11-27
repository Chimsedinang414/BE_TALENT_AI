package com.searchjob.company.application.dto.response;

import com.searchjob.company.domain.model.CompanyDocumentType;
import com.searchjob.company.domain.model.DocumentVerificationStatus;
import java.time.Instant;
import java.util.UUID;

public record CompanyDocumentResponse(

        UUID id,

        UUID companyId,

        CompanyDocumentType documentType,

        String fileName,

        String fileUrl,

        Long fileSize,

        String mimeType,

        DocumentVerificationStatus status,

        String rejectionReason,

        Instant uploadedAt,

        Instant verifiedAt
) {}
