package com.searchjob.profile.adapter.out.persistence.repository;

import com.searchjob.profile.adapter.out.persistence.document.EducationDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface EducationMongoRepository extends MongoRepository<EducationDocument, String> {
    List<EducationDocument> findAllByUserIdOrderByStartDateDesc(String userId);
    Optional<EducationDocument> findByUserIdAndId(String userId, String id);
}
