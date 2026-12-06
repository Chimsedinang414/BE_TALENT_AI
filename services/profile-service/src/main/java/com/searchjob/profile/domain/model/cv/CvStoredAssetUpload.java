package com.searchjob.profile.domain.model.cv;

/**
 * Metadata returned by the outbound storage adapter after persisting an original CV image asset.
 */
public record CvStoredAssetUpload(
        String storageProvider,
        String storageKey,
        String resourceType,
        String mimeType,
        int width,
        int height,
        long sizeBytes
) {
}
