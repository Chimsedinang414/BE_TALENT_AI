package com.searchjob.profile.adapter.out.persistence.repository;

import com.searchjob.profile.adapter.out.persistence.document.ResumeDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ResumeMongoRepository extends MongoRepository<ResumeDocument, String> {
    List<ResumeDocument> findAllByUserIdOrderByCreatedAtDesc(String userId);
    List<ResumeDocument> findAllByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId);
    Optional<ResumeDocument> findByUserIdAndId(String userId, String id);
    Optional<ResumeDocument> findTopByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId);
    boolean existsByUserIdAndCvId(String userId, String cvId);
}
