package com.searchjob.profile.domain.model;

/**
 * Framework-agnostic binary file payload extracted from an inbound request.
 */
public record FilePayload(
        String originalFilename,
        String contentType,
        long sizeBytes,
        byte[] content
) {
    public boolean isEmpty() {
        return sizeBytes <= 0 || content == null || content.length == 0;
    }
}
