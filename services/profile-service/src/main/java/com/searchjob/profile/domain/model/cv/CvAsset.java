package com.searchjob.profile.domain.model.cv;

import java.time.Instant;

/**
 * Private media asset (such as a CV avatar) owned by a candidate and stored via an external media provider.
 */
public record CvAsset(
        String id,
        String ownerId,
        String kind,
        String storageProvider,
        String storageKey,
        String resourceType,
        String mimeType,
        int width,
        int height,
        long sizeBytes,
        Instant createdAt
) {
}
