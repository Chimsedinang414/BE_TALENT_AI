package com.searchjob.profile.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.Instant;
import java.util.List;

/**
 * Paginated list response DTO for CV documents without full Tiptap content payloads.
 */
public record CvDocumentListResponse(
        List<Item> items,
        Meta meta
) {
    /**
     * Summary item entry for an editor CV document.
     */
    public record Item(
            String id,
            String source,
            String title,
            String templateId,
            String locale,
            int version,
            @JsonFormat(shape = JsonFormat.Shape.STRING, timezone = "UTC")
            Instant createdAt,
            @JsonFormat(shape = JsonFormat.Shape.STRING, timezone = "UTC")
            Instant updatedAt
    ) {
    }

    /**
     * 1-based pagination metadata.
     */
    public record Meta(
            int page,
            int pageSize,
            long totalItems,
            int totalPages
    ) {
    }
}
