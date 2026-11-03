package com.searchjob.payment.repository;

import com.searchjob.payment.entity.IdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, String> {

    Optional<IdempotencyKey> findByKeyAndExpiresAtAfter(String key, Instant now);

    void deleteByExpiresAtBefore(Instant now);
}

