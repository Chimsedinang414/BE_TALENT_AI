package com.searchjob.profile.domain.model.cv;

/**
 * Creation lineage and idempotency metadata recorded when a CV document is created.
 */
public record CvCreationInfo(
        CvOperationType operationType,
        String sourceDocumentId,
        Integer sourceVersion,
        String clientRequestId,
        String requestHash
) {
}
