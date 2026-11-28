package com.searchjob.profile.adapter.in.web.dto.response;

import com.searchjob.profile.domain.model.Certificate;

import java.time.Instant;

/** Web response DTO matching the JSON serialization contract of certificate items. */
public record CertificateResponse(
        String id,
        String userId,
        String name,
        String issuer,
        String credentialId,
        String credentialUrl,
        String attachmentUrl,
        String attachmentPublicId,
        String attachmentResourceType,
        String attachmentFileName,
        String attachmentContentType,
        Instant issuedAt,
        Instant expiresAt
) {
    public static CertificateResponse from(Certificate certificate) {
        return new CertificateResponse(
                certificate.getId(),
                certificate.getUserId(),
                certificate.getName(),
                certificate.getIssuer(),
                certificate.getCredentialId(),
                certificate.getCredentialUrl(),
                certificate.getAttachmentUrl(),
                certificate.getAttachmentPublicId(),
                certificate.getAttachmentResourceType(),
                certificate.getAttachmentFileName(),
                certificate.getAttachmentContentType(),
                certificate.getIssuedAt(),
                certificate.getExpiresAt()
        );
    }
}
