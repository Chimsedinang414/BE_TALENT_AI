package com.searchjob.profile.adapter.out.persistence;

import com.searchjob.profile.adapter.out.persistence.mapper.ProfilePersistenceMapper;
import com.searchjob.profile.adapter.out.persistence.repository.ProfileMongoRepository;
import com.searchjob.profile.application.port.out.ProfilePersistencePort;
import com.searchjob.profile.domain.model.Profile;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** MongoDB adapter implementing {@link ProfilePersistencePort}. */
@Component
public class ProfilePersistenceAdapter implements ProfilePersistencePort {

    private final ProfileMongoRepository repository;
    private final ProfilePersistenceMapper mapper;

    public ProfilePersistenceAdapter(ProfileMongoRepository repository, ProfilePersistenceMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public Optional<Profile> findByUserId(String userId) {
        return repository.findByUserId(userId).map(mapper::toDomain);
    }

    @Override
    public Profile save(Profile profile) {
        return mapper.toDomain(repository.save(mapper.toDocument(profile)));
    }
}
