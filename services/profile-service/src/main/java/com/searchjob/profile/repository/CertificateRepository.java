package com.searchjob.profile.repository;

import com.searchjob.profile.entity.Certificate;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;
import java.util.Optional;

public interface CertificateRepository extends MongoRepository<Certificate,String> {
    List<Certificate> findAllByUserIdOrderByIssuedAtDesc(String userId);
    Optional<Certificate> findByUserIdAndId(String userId,String id);
}
