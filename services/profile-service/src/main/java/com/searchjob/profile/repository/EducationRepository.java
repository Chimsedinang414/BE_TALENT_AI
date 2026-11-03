package com.searchjob.profile.repository;

import com.searchjob.profile.entity.Education;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;
import java.util.Optional;

public interface EducationRepository extends MongoRepository<Education,String> {
    List<Education> findAllByUserIdOrderByStartDateDesc(String userId);
    Optional<Education> findByUserIdAndId(String userId,String id);
}
