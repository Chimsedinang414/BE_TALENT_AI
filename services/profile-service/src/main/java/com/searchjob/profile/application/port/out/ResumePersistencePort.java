package com.searchjob.profile.application.port.out;

import com.searchjob.profile.domain.model.Resume;

import java.util.List;
import java.util.Optional;

/** Outbound persistence port for candidate resumes (CVs). */
public interface ResumePersistencePort {

    List<Resume> findAllByUserIdOrderByCreatedAtDesc(String userId);

    List<Resume> findAllByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId);

    Optional<Resume> findByUserIdAndId(String userId, String id);

    Optional<Resume> findById(String id);

    Optional<Resume> findTopByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId);

    boolean existsByUserIdAndCvId(String userId, String cvId);

    Resume save(Resume resume);

    void delete(Resume resume);
}
