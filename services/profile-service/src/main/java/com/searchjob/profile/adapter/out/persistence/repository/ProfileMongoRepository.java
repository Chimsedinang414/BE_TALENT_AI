package com.searchjob.profile.adapter.out.persistence.repository;

import com.searchjob.profile.adapter.out.persistence.document.ProfileDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface ProfileMongoRepository extends MongoRepository<ProfileDocument, String> {
    Optional<ProfileDocument> findByUserId(String userId);
}
