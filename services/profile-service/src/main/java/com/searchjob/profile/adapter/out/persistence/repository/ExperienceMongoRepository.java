package com.searchjob.profile.adapter.out.persistence.repository;

import com.searchjob.profile.adapter.out.persistence.document.ExperienceDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ExperienceMongoRepository extends MongoRepository<ExperienceDocument, String> {
    List<ExperienceDocument> findAllByUserIdOrderByStartDateDesc(String userId);
    Optional<ExperienceDocument> findByUserIdAndId(String userId, String id);
}
