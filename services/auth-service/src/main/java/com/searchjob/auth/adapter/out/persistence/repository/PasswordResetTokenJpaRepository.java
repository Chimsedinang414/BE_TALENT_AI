package com.searchjob.auth.adapter.out.persistence.repository;

import com.searchjob.auth.adapter.out.persistence.entity.PasswordResetTokenJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface PasswordResetTokenJpaRepository extends JpaRepository<PasswordResetTokenJpaEntity, UUID> {
    Optional<PasswordResetTokenJpaEntity> findByTokenHash(String tokenHash);

    @Modifying
    @Query("DELETE FROM PasswordResetTokenJpaEntity t WHERE t.user.id = :userId")
    void deleteAllByUserId(@Param("userId") UUID userId);
}
