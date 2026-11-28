package com.searchjob.profile.application.port.out;

import com.searchjob.profile.domain.model.Education;

import java.util.List;
import java.util.Optional;

/** Outbound persistence port for candidate education history. */
public interface EducationPersistencePort {

    List<Education> findAllByUserIdOrderByStartDateDesc(String userId);

    Optional<Education> findByUserIdAndId(String userId, String id);

    Education save(Education education);

    void delete(Education education);
}
