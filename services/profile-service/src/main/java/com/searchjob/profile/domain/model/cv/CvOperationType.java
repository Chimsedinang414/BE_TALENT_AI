package com.searchjob.profile.domain.model.cv;

/**
 * Operation that originally created a CV document, used for lineage and idempotency hashing.
 */
public enum CvOperationType {
    CREATE_TEMPLATE,
    CREATE_CONTENT,
    DUPLICATE
}
