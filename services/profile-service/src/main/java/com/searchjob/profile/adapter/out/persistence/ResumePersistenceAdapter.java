package com.searchjob.profile.adapter.out.persistence;

import com.searchjob.profile.adapter.out.persistence.mapper.ProfilePersistenceMapper;
import com.searchjob.profile.adapter.out.persistence.repository.ResumeMongoRepository;
import com.searchjob.profile.application.port.out.ResumePersistencePort;
import com.searchjob.profile.domain.model.Resume;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** MongoDB adapter implementing {@link ResumePersistencePort}. */
@Component
public class ResumePersistenceAdapter implements ResumePersistencePort {

    private final ResumeMongoRepository repository;
    private final ProfilePersistenceMapper mapper;

    public ResumePersistenceAdapter(ResumeMongoRepository repository, ProfilePersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public List<Resume> findAllByUserIdOrderByCreatedAtDesc(String userId) {
        return repository.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Resume> findAllByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId) {
        return repository.findAllByUserIdAndCvIdOrderByVersionDesc(userId, cvId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<Resume> findByUserIdAndId(String userId, String id) {
        return repository.findByUserIdAndId(userId, id).map(mapper::toDomain);
    }

    @Override
    public Optional<Resume> findById(String id) {
        return repository.findById(id).map(mapper::toDomain);
    }

    @Override
    public Optional<Resume> findTopByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId) {
        return repository.findTopByUserIdAndCvIdOrderByVersionDesc(userId, cvId).map(mapper::toDomain);
    }

    @Override
    public boolean existsByUserIdAndCvId(String userId, String cvId) {
        return repository.existsByUserIdAndCvId(userId, cvId);
    }

    @Override
    public Resume save(Resume resume) {
        return mapper.toDomain(repository.save(mapper.toDocument(resume)));
    }

    @Override
    public void delete(Resume resume) {
        repository.delete(mapper.toDocument(resume));
    }
}
