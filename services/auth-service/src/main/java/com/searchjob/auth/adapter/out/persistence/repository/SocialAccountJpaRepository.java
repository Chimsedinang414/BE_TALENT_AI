package com.searchjob.auth.adapter.out.persistence.repository;

import com.searchjob.auth.adapter.out.persistence.entity.SocialAccountJpaEntity;
import com.searchjob.auth.domain.model.AuthProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SocialAccountJpaRepository extends JpaRepository<SocialAccountJpaEntity, UUID> {
    Optional<SocialAccountJpaEntity> findByProviderAndProviderUserId(AuthProvider provider, String providerUserId);
    boolean existsByProviderAndProviderUserId(AuthProvider provider, String providerUserId);
    List<SocialAccountJpaEntity> findAllByUserId(UUID userId);
}
