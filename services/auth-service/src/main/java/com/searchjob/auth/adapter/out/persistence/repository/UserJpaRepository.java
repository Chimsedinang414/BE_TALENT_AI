package com.searchjob.auth.adapter.out.persistence.repository;

import com.searchjob.auth.adapter.out.persistence.entity.UserJpaEntity;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.UserStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserJpaRepository extends JpaRepository<UserJpaEntity, UUID>, JpaSpecificationExecutor<UserJpaEntity> {

    Optional<UserJpaEntity> findByEmail(String email);

    boolean existsByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserJpaEntity u WHERE u.id = :id")
    Optional<UserJpaEntity> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            SELECT COUNT(DISTINCT u.id)
            FROM UserJpaEntity u
            JOIN u.roles r
            WHERE r.name = :roleName
              AND u.status = :status
              AND u.id <> :excludedUserId
            """)
    long countActiveAdminsExcluding(
            @Param("excludedUserId") UUID excludedUserId,
            @Param("roleName") RoleName roleName,
            @Param("status") UserStatus status);
}
