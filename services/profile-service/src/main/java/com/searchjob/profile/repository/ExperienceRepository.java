package com.searchjob.profile.repository;

import com.searchjob.profile.entity.Experience;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;
import java.util.Optional;

public interface ExperienceRepository extends MongoRepository<Experience,String> {
    List<Experience> findAllByUserIdOrderByStartDateDesc(String userId);
    Optional<Experience> findByUserIdAndId(String userId,String id);
}
