package com.searchjob.profile.adapter.out.persistence;

import com.searchjob.profile.adapter.out.persistence.mapper.ProfilePersistenceMapper;
import com.searchjob.profile.adapter.out.persistence.repository.EducationMongoRepository;
import com.searchjob.profile.application.port.out.EducationPersistencePort;
import com.searchjob.profile.domain.model.Education;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** MongoDB adapter implementing {@link EducationPersistencePort}. */
@Component
public class EducationPersistenceAdapter implements EducationPersistencePort {

    private final EducationMongoRepository repository;
    private final ProfilePersistenceMapper mapper;

    public EducationPersistenceAdapter(EducationMongoRepository repository, ProfilePersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public List<Education> findAllByUserIdOrderByStartDateDesc(String userId) {
        return repository.findAllByUserIdOrderByStartDateDesc(userId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<Education> findByUserIdAndId(String userId, String id) {
        return repository.findByUserIdAndId(userId, id).map(mapper::toDomain);
    }

    @Override
    public Education save(Education education) {
        return mapper.toDomain(repository.save(mapper.toDocument(education)));
    }

    @Override
    public void delete(Education education) {
        repository.delete(mapper.toDocument(education));
    }
}
