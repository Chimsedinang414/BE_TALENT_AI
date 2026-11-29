package com.searchjob.profile.application.port.in;

import com.searchjob.profile.domain.model.Certificate;
import com.searchjob.profile.domain.model.FilePayload;

import java.util.List;

/** Inbound port for managing candidate certificates and their cloud attachments. */
public interface CertificateUseCases {

    List<Certificate> getCertificates(String userId);

    Certificate addCertificate(String userId, AddCertificateCommand command);

    Certificate uploadCertificateAttachment(String userId, String certificateId, FilePayload file);

    void deleteCertificateAttachment(String userId, String certificateId);

    void deleteCertificate(String userId, String certificateId);
}
