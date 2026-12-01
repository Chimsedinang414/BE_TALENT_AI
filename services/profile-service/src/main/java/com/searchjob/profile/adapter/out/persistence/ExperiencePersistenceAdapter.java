package com.searchjob.profile.adapter.out.persistence;

import com.searchjob.profile.adapter.out.persistence.mapper.ProfilePersistenceMapper;
import com.searchjob.profile.adapter.out.persistence.repository.ExperienceMongoRepository;
import com.searchjob.profile.application.port.out.ExperiencePersistencePort;
import com.searchjob.profile.domain.model.Experience;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** MongoDB adapter implementing {@link ExperiencePersistencePort}. */
@Component
public class ExperiencePersistenceAdapter implements ExperiencePersistencePort {

    private final ExperienceMongoRepository repository;
    private final ProfilePersistenceMapper mapper;

    public ExperiencePersistenceAdapter(ExperienceMongoRepository repository, ProfilePersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public List<Experience> findAllByUserIdOrderByStartDateDesc(String userId) {
        return repository.findAllByUserIdOrderByStartDateDesc(userId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<Experience> findByUserIdAndId(String userId, String id) {
        return repository.findByUserIdAndId(userId, id).map(mapper::toDomain);
    }

    @Override
    public Experience save(Experience experience) {
        return mapper.toDomain(repository.save(mapper.toDocument(experience)));
    }

    @Override
    public void delete(Experience experience) {
        repository.delete(mapper.toDocument(experience));
    }
}
