package com.searchjob.profile.application.port.in;

import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.cv.CvAsset;
import com.searchjob.profile.domain.model.cv.CvDocument;
import com.searchjob.profile.domain.model.cv.CvDocumentSummary;
import com.searchjob.profile.domain.model.cv.CvMediaData;
import com.searchjob.profile.domain.model.cv.CvPage;

import java.util.List;
import java.util.Map;

/**
 * Inbound port for creating, reading, updating, duplicating, soft-deleting, and attaching media to CV documents.
 */
public interface CvDocumentUseCases {

    CvPage<CvDocumentSummary> listDocuments(String ownerId, int page, int size);

    CvDocumentResult getDocument(String ownerId, String documentId);

    CvCreateResult createFromTemplate(CreateFromTemplateCommand command);

    CvCreateResult createFromContent(CreateFromContentCommand command);

    CvCreateResult duplicateDocument(DuplicateCvDocumentCommand command);

    CvDocumentResult updateDocument(UpdateCvDocumentCommand command);

    void deleteDocument(DeleteCvDocumentCommand command);

    CvAsset uploadAvatar(UploadCvAvatarCommand command);

    CvMediaData getMedia(String ownerId, String documentId, String assetId);

    record CvDocumentResult(CvDocument document, List<CvAsset> assets) {
        public CvDocumentResult {
            assets = assets == null ? List.of() : List.copyOf(assets);
        }
    }

    record CvCreateResult(CvDocument document, List<CvAsset> assets, boolean replayed) {
        public CvCreateResult {
            assets = assets == null ? List.of() : List.copyOf(assets);
        }

        public CvDocumentResult toDocumentResult() {
            return new CvDocumentResult(document, assets);
        }
    }

    record CreateFromTemplateCommand(
            String ownerId,
            String templateId,
            String locale,
            String title,
            String clientRequestId
    ) {
    }

    record CreateFromContentCommand(
            String ownerId,
            String title,
            String templateId,
            String locale,
            Integer schemaVersion,
            Map<String, Object> content,
            String clientRequestId
    ) {
    }

    record DuplicateCvDocumentCommand(
            String ownerId,
            String sourceDocumentId,
            Integer sourceVersion,
            String title,
            String clientRequestId
    ) {
    }

    record UpdateCvDocumentCommand(
            String ownerId,
            String documentId,
            int expectedVersion,
            String title,
            String templateId,
            String locale,
            Integer schemaVersion,
            Map<String, Object> content
    ) {
    }

    record DeleteCvDocumentCommand(
            String ownerId,
            String documentId,
            int expectedVersion
    ) {
    }

    record UploadCvAvatarCommand(
            String ownerId,
            String documentId,
            FilePayload file
    ) {
    }
}
