package com.searchjob.profile.repository;

import com.searchjob.profile.entity.Resume;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;
import java.util.Optional;

public interface ResumeRepository extends MongoRepository<Resume, String> {
    List<Resume> findAllByUserIdOrderByCreatedAtDesc(String userId);
    List<Resume> findAllByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId);
    Optional<Resume> findByUserIdAndId(String userId, String id);
    Optional<Resume> findTopByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId);
    boolean existsByUserIdAndCvId(String userId, String cvId);
}
