package com.searchjob.profile.adapter.in.web.dto.response;

/**
 * Response DTO for a private CV asset with its authenticated proxy download URL.
 */
public record CvAssetResponse(
        String id,
        String url,
        String mimeType,
        int width,
        int height,
        long sizeBytes
) {
}
