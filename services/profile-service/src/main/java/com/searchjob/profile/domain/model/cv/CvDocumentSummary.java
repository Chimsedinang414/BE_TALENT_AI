package com.searchjob.profile.domain.model.cv;

import java.time.Instant;

/**
 * Lightweight projection of a CV document for paginated list views without full Tiptap content.
 */
public record CvDocumentSummary(
        String id,
        String ownerId,
        String title,
        String templateId,
        String locale,
        int schemaVersion,
        int version,
        Instant createdAt,
        Instant updatedAt
) {
}
