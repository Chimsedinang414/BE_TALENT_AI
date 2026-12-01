package com.searchjob.payment.application.port.out;

import com.searchjob.payment.domain.model.IdempotencyRecord;

import java.time.Instant;
import java.util.Optional;

/** Outbound persistence port for idempotency keys and cached order responses. */
public interface IdempotencyPersistencePort {

    Optional<IdempotencyRecord> findByKeyAndExpiresAtAfter(String key, Instant now);

    IdempotencyRecord saveIdempotencyKey(IdempotencyRecord record);

    void deleteByExpiresAtBefore(Instant now);

    default int purgeExpiredKeys(Instant now) {
        deleteByExpiresAtBefore(now);
        return 0;
    }

    default boolean tryClaimKey(IdempotencyRecord placeholder) {
        Optional<IdempotencyRecord> existing = findByKeyAndExpiresAtAfter(placeholder.getKey(), Instant.now());
        if (existing.isPresent()) {
            return false;
        }
        saveIdempotencyKey(placeholder);
        return true;
    }

    default void releaseKey(String key) {
        // Implemented by persistence adapters to allow retries after transient creation errors.
    }
}
