package com.searchjob.payment.adapter.out.persistence.repository;

import com.searchjob.payment.adapter.out.persistence.entity.IdempotencyKeyJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

/** Spring Data JPA repository for {@link IdempotencyKeyJpaEntity}. */
@Repository
public interface IdempotencyKeyJpaRepository extends JpaRepository<IdempotencyKeyJpaEntity, String> {

    Optional<IdempotencyKeyJpaEntity> findByKeyAndExpiresAtAfter(String key, Instant now);

    @Modifying
    @Query("DELETE FROM IdempotencyKeyJpaEntity i WHERE i.expiresAt < :now")
    int deleteByExpiresAtBefore(@Param("now") Instant now);

    @Modifying
    @Query("DELETE FROM IdempotencyKeyJpaEntity i WHERE i.key = :key AND i.expiresAt <= :now")
    int deleteIfExpired(@Param("key") String key, @Param("now") Instant now);

    @Modifying
    @Query("DELETE FROM IdempotencyKeyJpaEntity i WHERE i.key = :key")
    void deleteByKeyDirect(@Param("key") String key);
}
