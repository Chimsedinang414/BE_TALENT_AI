package com.searchjob.profile.application.port.out;

import com.searchjob.profile.domain.model.Experience;

import java.util.List;
import java.util.Optional;

/** Outbound persistence port for candidate work experiences. */
public interface ExperiencePersistencePort {

    List<Experience> findAllByUserIdOrderByStartDateDesc(String userId);

    Optional<Experience> findByUserIdAndId(String userId, String id);

    Experience save(Experience experience);

    void delete(Experience experience);
}
