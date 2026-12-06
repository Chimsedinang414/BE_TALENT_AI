package com.searchjob.profile.domain.model.cv;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Pure domain aggregate representing an editable Tiptap CV document with optimistic locking version.
 */
public record CvDocument(
        String id,
        String ownerId,
        String title,
        String templateId,
        String locale,
        int schemaVersion,
        int version,
        Map<String, Object> content,
        List<String> referencedAssetIds,
        CvCreationInfo creationInfo,
        boolean deleted,
        Instant createdAt,
        Instant updatedAt,
        Instant deletedAt
) {
    public CvDocument {
        content = CvContentCopySupport.deepImmutableMap(content);
        referencedAssetIds = referencedAssetIds == null ? List.of() : List.copyOf(referencedAssetIds);
    }

    public CvDocumentSummary toSummary() {
        return new CvDocumentSummary(
                id,
                ownerId,
                title,
                templateId,
                locale,
                schemaVersion,
                version,
                createdAt,
                updatedAt
        );
    }
}
