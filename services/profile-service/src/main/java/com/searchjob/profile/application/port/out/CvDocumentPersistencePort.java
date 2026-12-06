package com.searchjob.profile.application.port.out;

import com.searchjob.profile.domain.model.cv.CvDocument;
import com.searchjob.profile.domain.model.cv.CvDocumentSummary;
import com.searchjob.profile.domain.model.cv.CvPage;

import java.time.Instant;
import java.util.Optional;

/**
 * Outbound persistence port for CV documents supporting idempotent insert and CAS versioned updates.
 */
public interface CvDocumentPersistencePort {

    /**
     * Finds a document (including soft-deleted records) by owner and clientRequestId for idempotency replay checks.
     */
    Optional<CvDocument> findByOwnerIdAndClientRequestId(String ownerId, String clientRequestId);

    /**
     * Atomically inserts a new CV document, handling unique (ownerId, clientRequestId) race conditions.
     */
    IdempotentInsertResult insertIdempotent(CvDocument document);

    Optional<CvDocument> findActiveByOwnerIdAndId(String ownerId, String id);

    CvPage<CvDocumentSummary> findActivePageByOwnerId(String ownerId, int page, int size);

    /**
     * Atomically updates an active document only if its current version equals {@code expectedVersion}.
     */
    Optional<CvDocument> updateIfVersionMatches(CvDocument document, int expectedVersion);

    /**
     * Atomically soft-deletes an active document only if its current version equals {@code expectedVersion}.
     */
    boolean softDeleteIfVersionMatches(String ownerId, String id, int expectedVersion, Instant deletedAt);

    record IdempotentInsertResult(CvDocument document, boolean inserted) {
    }
}
