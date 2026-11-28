package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.in.AddCertificateCommand;
import com.searchjob.profile.application.port.in.CertificateUseCases;
import com.searchjob.profile.application.port.out.CertificatePersistencePort;
import com.searchjob.profile.application.port.out.MediaStoragePort;
import com.searchjob.profile.domain.exception.ResourceNotFoundException;
import com.searchjob.profile.domain.model.Certificate;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.MediaUploadResult;
import com.searchjob.profile.domain.service.DocumentFileValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Pure Java application service managing candidate certificates and their cloud attachments.
 */
public class CertificateApplicationService implements CertificateUseCases {

    private static final Logger log = LoggerFactory.getLogger(CertificateApplicationService.class);

    private final CertificatePersistencePort certificatePort;
    private final MediaStoragePort mediaStoragePort;

    public CertificateApplicationService(CertificatePersistencePort certificatePort,
                                         MediaStoragePort mediaStoragePort) {
        this.certificatePort = certificatePort;
        this.mediaStoragePort = mediaStoragePort;
    }

    public CertificateApplicationService(CertificatePersistencePort certificatePort) {
        this(certificatePort, null);
    }

    @Override
    public List<Certificate> getCertificates(String userId) {
        return certificatePort.findAllByUserIdOrderByIssuedAtDesc(userId);
    }

    @Override
    public Certificate addCertificate(String userId, AddCertificateCommand command) {
        Certificate certificate = Certificate.create(
                userId,
                command.name(),
                command.issuer(),
                command.credentialId(),
                command.credentialUrl(),
                command.issuedAt(),
                command.expiresAt()
        );
        return certificatePort.save(certificate);
    }

    @Override
    public Certificate uploadCertificateAttachment(String userId, String certificateId, FilePayload file) {
        MediaStoragePort storage = MediaStorageSupport.requireConfigured(mediaStoragePort);
        String contentType = DocumentFileValidator.validateAndDetectCertificateContentType(file);
        Certificate certificate = requireOwnedCertificate(userId, certificateId);

        boolean isImage = contentType.startsWith("image/");
        String resourceType = isImage ? "image" : "raw";
        MediaUploadResult result = isImage
                ? storage.uploadImage(file, "certificates/" + userId)
                : storage.uploadRaw(file, "certificates/" + userId);

        String previousPublicId = certificate.getAttachmentPublicId();
        String previousResourceType = certificate.getAttachmentResourceType();
        String sanitizedFileName = DocumentFileValidator.sanitizeFileName(file.originalFilename(), "certificate");

        certificate.attachFile(result.secureUrl(), result.publicId(), resourceType, sanitizedFileName, contentType);
        Certificate saved;
        try {
            saved = certificatePort.save(certificate);
        } catch (RuntimeException ex) {
            // Roll back the orphaned upload if persistence fails.
            MediaStorageSupport.deleteSafely(storage, result.publicId(), resourceType,
                    "unlinked certificate attachment", log);
            throw ex;
        }
        MediaStorageSupport.deleteSafely(storage, previousPublicId, previousResourceType,
                "replaced certificate attachment", log);
        return saved;
    }

    @Override
    public void deleteCertificateAttachment(String userId, String certificateId) {
        Certificate certificate = requireOwnedCertificate(userId, certificateId);
        String previousPublicId = certificate.getAttachmentPublicId();
        String previousResourceType = certificate.getAttachmentResourceType();
        certificate.clearAttachment();
        certificatePort.save(certificate);
        MediaStorageSupport.deleteSafely(mediaStoragePort, previousPublicId, previousResourceType,
                "certificate attachment", log);
    }

    @Override
    public void deleteCertificate(String userId, String certificateId) {
        Certificate certificate = requireOwnedCertificate(userId, certificateId);
        certificatePort.delete(certificate);
        MediaStorageSupport.deleteSafely(mediaStoragePort, certificate.getAttachmentPublicId(),
                certificate.getAttachmentResourceType(), "certificate attachment", log);
    }

    private Certificate requireOwnedCertificate(String userId, String certificateId) {
        return certificatePort.findByUserIdAndId(userId, certificateId)
                .orElseThrow(() -> new ResourceNotFoundException("Certificate not found"));
    }
}
