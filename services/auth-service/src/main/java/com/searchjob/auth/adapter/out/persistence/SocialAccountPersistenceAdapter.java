package com.searchjob.auth.adapter.out.persistence;

import com.searchjob.auth.adapter.out.persistence.mapper.AuthPersistenceMapper;
import com.searchjob.auth.adapter.out.persistence.repository.SocialAccountJpaRepository;
import com.searchjob.auth.adapter.out.persistence.repository.UserJpaRepository;
import com.searchjob.auth.application.port.out.SocialAccountPersistencePort;
import com.searchjob.auth.domain.model.AuthProvider;
import com.searchjob.auth.domain.model.SocialAccount;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** JPA adapter implementing {@link SocialAccountPersistencePort}. */
@Component
public class SocialAccountPersistenceAdapter implements SocialAccountPersistencePort {

    private final SocialAccountJpaRepository repository;
    private final UserJpaRepository userJpaRepository;
    private final AuthPersistenceMapper mapper;

    public SocialAccountPersistenceAdapter(
            SocialAccountJpaRepository repository,
            UserJpaRepository userJpaRepository,
            AuthPersistenceMapper mapper) {
        this.repository = repository;
        this.userJpaRepository = userJpaRepository;
        this.mapper = mapper;
    }

    @Override
    public Optional<SocialAccount> findByProviderAndProviderUserId(AuthProvider provider, String providerUserId) {
        return repository.findByProviderAndProviderUserId(provider, providerUserId).map(mapper::toDomain);
    }

    @Override
    public boolean existsByProviderAndProviderUserId(AuthProvider provider, String providerUserId) {
        return repository.existsByProviderAndProviderUserId(provider, providerUserId);
    }

    @Override
    public List<SocialAccount> findAllByUserId(UUID userId) {
        return repository.findAllByUserId(userId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public SocialAccount save(SocialAccount socialAccount) {
        var userRef = userJpaRepository.getReferenceById(socialAccount.getUserId());
        return mapper.toDomain(repository.save(mapper.toEntity(socialAccount, userRef)));
    }
}
