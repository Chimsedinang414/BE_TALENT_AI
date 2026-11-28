package com.searchjob.profile.application.port.out;

import com.searchjob.profile.domain.model.Certificate;

import java.util.List;
import java.util.Optional;

/** Outbound persistence port for candidate certificates. */
public interface CertificatePersistencePort {

    List<Certificate> findAllByUserIdOrderByIssuedAtDesc(String userId);

    Optional<Certificate> findByUserIdAndId(String userId, String id);

    Certificate save(Certificate certificate);

    void delete(Certificate certificate);
}
