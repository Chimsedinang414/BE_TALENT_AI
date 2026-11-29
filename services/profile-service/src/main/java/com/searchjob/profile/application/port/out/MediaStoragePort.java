package com.searchjob.profile.application.port.out;

import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.MediaUploadResult;

/** Outbound port for uploading, deleting, and transforming candidate media assets. */
public interface MediaStoragePort {

    MediaUploadResult uploadImage(FilePayload file, String subFolder);

    MediaUploadResult uploadRaw(FilePayload file, String subFolder);

    void delete(String publicId, String resourceType);

    String buildTransformedUrl(String publicId, int width, int height, String crop);

    /**
     * Generates a time-limited signed URL for accessing a private/raw document (e.g. CV).
     *
     * @param publicId   storage asset identifier
     * @param ttlSeconds validity duration in seconds
     * @return signed URL or {@code null} when not supported
     */
    default String buildSignedRawUrl(String publicId, long ttlSeconds) {
        return null;
    }
}
