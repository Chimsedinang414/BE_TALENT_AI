package com.searchjob.profile.domain.exception;

/**
 * Raised when an optimistic-locking CAS update/delete or source version check fails.
 */
public class CvVersionConflictException extends ProfileDomainException {

    public static final String ERROR_CODE = "CV_VERSION_CONFLICT";

    private final String documentId;
    private final int expectedVersion;
    private final int currentVersion;

    public CvVersionConflictException(String documentId, int expectedVersion, int currentVersion) {
        super(ERROR_CODE, "CV document version conflict for " + documentId
                + ": expected " + expectedVersion + ", current " + currentVersion);
        this.documentId = documentId;
        this.expectedVersion = expectedVersion;
        this.currentVersion = currentVersion;
    }

    public String getDocumentId() {
        return documentId;
    }

    public int getExpectedVersion() {
        return expectedVersion;
    }

    public int getCurrentVersion() {
        return currentVersion;
    }
}
