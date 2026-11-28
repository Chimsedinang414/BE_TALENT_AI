package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.out.MediaStoragePort;
import com.searchjob.profile.domain.exception.MediaStorageUnavailableException;
import org.slf4j.Logger;

/**
 * Shared package-private guard and best-effort asset deletion helper for media storage consumers.
 */
final class MediaStorageSupport {

    private MediaStorageSupport() {
    }

    static MediaStoragePort requireConfigured(MediaStoragePort mediaStoragePort) {
        if (mediaStoragePort == null) {
            throw new MediaStorageUnavailableException("Cloudinary service is not configured");
        }
        return mediaStoragePort;
    }

    static void deleteSafely(MediaStoragePort mediaStoragePort, String publicId,
                             String resourceType, String contextTag, Logger log) {
        if (mediaStoragePort == null || publicId == null || publicId.isBlank()) {
            return;
        }
        try {
            log.info("[Storage] Deleting {} from storage: publicId={}", contextTag, publicId);
            mediaStoragePort.delete(publicId, resourceType);
        } catch (Exception ex) {
            log.warn("[Storage] Failed to delete {} from storage: {}", contextTag, ex.getMessage());
        }
    }
}
