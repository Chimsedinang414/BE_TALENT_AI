package com.searchjob.chat.domain.port.out;

import com.searchjob.chat.domain.port.in.BulkMessageUseCase.Result;

import java.time.Instant;
import java.util.Optional;
import java.util.function.Supplier;

public interface BulkRequestPort {
    Optional<Result> replay(String key, String fingerprint, Instant now);
    boolean claim(String key, String fingerprint, String owner, Instant now);
    void complete(String key, String owner, Result result);

    /** Commit the message and inbox together before sending any realtime event. */
    <T> T inTransaction(Supplier<T> work);
}
