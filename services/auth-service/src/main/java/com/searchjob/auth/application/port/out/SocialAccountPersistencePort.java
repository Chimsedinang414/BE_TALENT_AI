package com.searchjob.auth.application.port.out;

import com.searchjob.auth.domain.model.AuthProvider;
import com.searchjob.auth.domain.model.SocialAccount;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound persistence port for linked social OAuth accounts. */
public interface SocialAccountPersistencePort {

    Optional<SocialAccount> findByProviderAndProviderUserId(AuthProvider provider, String providerUserId);

    boolean existsByProviderAndProviderUserId(AuthProvider provider, String providerUserId);

    List<SocialAccount> findAllByUserId(UUID userId);

    SocialAccount save(SocialAccount socialAccount);
}
