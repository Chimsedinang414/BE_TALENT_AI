package com.searchjob.profile.cloudinary;

import java.time.Instant;

/**
 * Immutable DTO representing the result of a file/media upload to Cloudinary.
 */
public record CloudinaryUploadResult(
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

