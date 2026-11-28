package com.searchjob.profile.adapter.out.persistence.repository;

import com.searchjob.profile.adapter.out.persistence.document.CertificateDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface CertificateMongoRepository extends MongoRepository<CertificateDocument, String> {
    List<CertificateDocument> findAllByUserIdOrderByIssuedAtDesc(String userId);
    Optional<CertificateDocument> findByUserIdAndId(String userId, String id);
}
