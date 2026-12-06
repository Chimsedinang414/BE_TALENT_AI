package com.searchjob.profile.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Response DTO for a CV document returned to the editor client.
 * Never exposes ownerId, creation metadata, deletedAt, or internal storage keys.
 */
public record CvDocumentResponse(
        String id,
        int version,
        int schemaVersion,
        String title,
        Map<String, Object> content,
        List<CvAssetResponse> assets,
        @JsonFormat(shape = JsonFormat.Shape.STRING, timezone = "UTC")
        Instant createdAt,
        @JsonFormat(shape = JsonFormat.Shape.STRING, timezone = "UTC")
        Instant updatedAt
) {
}
