package com.searchjob.profile.domain.model;

import java.time.Instant;

/**
 * Pure domain representation of a cloud media upload result.
 */
public record MediaUploadResult(
        String publicId,
        String url,
        String secureUrl,
        String format,
        String resourceType,
        long bytes,
        Integer width,
        Integer height,
        Instant createdAt
) {}
