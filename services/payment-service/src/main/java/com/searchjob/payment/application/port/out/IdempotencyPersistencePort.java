package com.searchjob.payment.application.port.out;

import com.searchjob.payment.entity.IdempotencyKey;
import java.time.Instant;
import java.util.Optional;

/** Idempotency storage required by order creation. */
public interface IdempotencyPersistencePort {
    Optional<IdempotencyKey> findByKeyAndExpiresAtAfter(String key, Instant now);
    IdempotencyKey saveIdempotencyKey(IdempotencyKey key);
    void deleteByExpiresAtBefore(Instant now);
}
