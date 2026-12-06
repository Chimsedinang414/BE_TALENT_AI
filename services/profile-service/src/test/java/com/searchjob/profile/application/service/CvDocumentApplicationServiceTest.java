package com.searchjob.profile.application.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CreateFromContentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CreateFromTemplateCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CvCreateResult;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.CvDocumentResult;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.DeleteCvDocumentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.DuplicateCvDocumentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.UpdateCvDocumentCommand;
import com.searchjob.profile.application.port.in.CvDocumentUseCases.UploadCvAvatarCommand;
import com.searchjob.profile.application.port.out.CvAssetPersistencePort;
import com.searchjob.profile.application.port.out.CvAssetStoragePort;
import com.searchjob.profile.application.port.out.CvDocumentPersistencePort;
import com.searchjob.profile.application.port.out.CvTemplateSeedPort;
import com.searchjob.profile.domain.exception.CvAssetInvalidException;
import com.searchjob.profile.domain.exception.CvDocumentNotFoundException;
import com.searchjob.profile.domain.exception.CvRequestKeyReusedException;
import com.searchjob.profile.domain.exception.CvTemplateImmutableException;
import com.searchjob.profile.domain.exception.CvValidationException;
import com.searchjob.profile.domain.exception.CvVersionConflictException;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.cv.CvAsset;
import com.searchjob.profile.domain.model.cv.CvContentCopySupport;
import com.searchjob.profile.domain.model.cv.CvDesign;
import com.searchjob.profile.domain.model.cv.CvDocument;
import com.searchjob.profile.domain.model.cv.CvDocumentSummary;
import com.searchjob.profile.domain.model.cv.CvMediaData;
import com.searchjob.profile.domain.model.cv.CvOperationType;
import com.searchjob.profile.domain.model.cv.CvPage;
import com.searchjob.profile.domain.model.cv.CvStoredAssetUpload;
import com.searchjob.profile.domain.model.cv.CvTemplateCatalog;
import com.searchjob.profile.domain.model.cv.CvTemplateItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CvDocumentApplicationServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private InMemoryCvTemplateSeedPort seedPort;
    private InMemoryCvDocumentPersistencePort documentPort;
    private InMemoryCvAssetPersistencePort assetPort;
    private FakeCvAssetStoragePort storagePort;
    private CvDocumentApplicationService service;

    @BeforeEach
    void setUp() throws IOException {
        seedPort = InMemoryCvTemplateSeedPort.fromResource();
        documentPort = new InMemoryCvDocumentPersistencePort();
        assetPort = new InMemoryCvAssetPersistencePort();
        storagePort = new FakeCvAssetStoragePort();
        service = new CvDocumentApplicationService(seedPort, documentPort, assetPort, storagePort);
    }

    @Test
    @DisplayName("Should create from template with idempotency replay and reject key reuse")
    void should_create_from_template_and_replay_idempotently() {
        CvCreateResult first = service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-1", "en", "My English CV", "req-1"));

        assertThat(first.replayed()).isFalse();
        assertThat(first.document().version()).isEqualTo(1);
        assertThat(first.document().templateId()).isEqualTo("modern-1");
        assertThat(first.document().locale()).isEqualTo("en");
        assertThat(first.document().creationInfo().operationType()).isEqualTo(CvOperationType.CREATE_TEMPLATE);

        CvCreateResult replay = service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-1", "en", "My English CV", "req-1"));

        assertThat(replay.replayed()).isTrue();
        assertThat(replay.document().id()).isEqualTo(first.document().id());

        assertThatThrownBy(() -> service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-2", "en", "My English CV", "req-1")))
                .isInstanceOf(CvRequestKeyReusedException.class);
    }

    @Test
    @DisplayName("Should return 404 on idempotent replay when created document was soft-deleted")
    void should_return_not_found_on_replay_of_deleted_document() {
        CvCreateResult created = service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-1", "vi", "Temp CV", "req-del-1"));

        service.deleteDocument(new DeleteCvDocumentCommand("user-1", created.document().id(), 1));

        assertThatThrownBy(() -> service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-1", "vi", "Temp CV", "req-del-1")))
                .isInstanceOf(CvDocumentNotFoundException.class);
    }

    @Test
    @DisplayName("Should check duplicate replay BEFORE source version check and allow replay after source mutates")
    void should_replay_duplicate_even_after_source_document_version_changes() {
        CvCreateResult source = service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-2", "vi", "Source CV", "req-src"));

        CvCreateResult dup1 = service.duplicateDocument(new DuplicateCvDocumentCommand(
                "user-1", source.document().id(), 1, "Copied CV", "req-dup-1"));
        assertThat(dup1.replayed()).isFalse();
        assertThat(dup1.document().creationInfo().operationType()).isEqualTo(CvOperationType.DUPLICATE);
        assertThat(dup1.document().creationInfo().sourceDocumentId()).isEqualTo(source.document().id());
        assertThat(dup1.document().creationInfo().sourceVersion()).isEqualTo(1);

        // Mutate source document so source.version becomes 2, then delete source
        service.updateDocument(new UpdateCvDocumentCommand(
                "user-1", source.document().id(), 1, "Source CV v2",
                "modern-2", "vi", 1, source.document().content()));
        service.deleteDocument(new DeleteCvDocumentCommand("user-1", source.document().id(), 2));

        // Replaying the duplicate with sourceVersion=1 MUST still succeed (replay checked before source lookup/version)
        CvCreateResult dupReplay = service.duplicateDocument(new DuplicateCvDocumentCommand(
                "user-1", source.document().id(), 1, "Copied CV", "req-dup-1"));
        assertThat(dupReplay.replayed()).isTrue();
        assertThat(dupReplay.document().id()).isEqualTo(dup1.document().id());
    }

    @Test
    @DisplayName("Should reject duplicate when sourceVersion mismatches")
    void should_reject_duplicate_on_source_version_mismatch() {
        CvCreateResult source = service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-2", "vi", "Source CV", null));

        assertThatThrownBy(() -> service.duplicateDocument(new DuplicateCvDocumentCommand(
                "user-1", source.document().id(), 99, "Copy", null)))
                .isInstanceOf(CvVersionConflictException.class)
                .satisfies(ex -> {
                    CvVersionConflictException conflict = (CvVersionConflictException) ex;
                    assertThat(conflict.getExpectedVersion()).isEqualTo(99);
                    assertThat(conflict.getCurrentVersion()).isEqualTo(1);
                });
    }

    @Test
    @DisplayName("Should enforce CAS version and templateId immutability on PUT")
    void should_enforce_cas_and_template_immutability_on_update() {
        CvCreateResult created = service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-1", "vi", "Original", null));
        String docId = created.document().id();

        assertThatThrownBy(() -> service.updateDocument(new UpdateCvDocumentCommand(
                "user-1", docId, 1, "Updated", "modern-2", "vi", 1, created.document().content())))
                .isInstanceOf(CvTemplateImmutableException.class);

        CvDocumentResult updated = service.updateDocument(new UpdateCvDocumentCommand(
                "user-1", docId, 1, "Updated Title", "modern-1", "vi", 1, created.document().content()));
        assertThat(updated.document().version()).isEqualTo(2);
        assertThat(updated.document().title()).isEqualTo("Updated Title");

        assertThatThrownBy(() -> service.updateDocument(new UpdateCvDocumentCommand(
                "user-1", docId, 1, "Stale", "modern-1", "vi", 1, created.document().content())))
                .isInstanceOf(CvVersionConflictException.class)
                .satisfies(ex -> {
                    CvVersionConflictException conflict = (CvVersionConflictException) ex;
                    assertThat(conflict.getDocumentId()).isEqualTo(docId);
                    assertThat(conflict.getExpectedVersion()).isEqualTo(1);
                    assertThat(conflict.getCurrentVersion()).isEqualTo(2);
                });
    }

    @Test
    @DisplayName("Should create from content and reject unowned referenced assets")
    @SuppressWarnings("unchecked")
    void should_create_from_content_and_verify_owned_assets() {
        Map<String, Object> content = CvContentCopySupport.deepMutableMap(
                seedPort.findSeedContent("modern-1").orElseThrow());

        CvCreateResult created = service.createFromContent(new CreateFromContentCommand(
                "user-1", "Custom CV", "modern-1", "vi", 1, content, "req-content-1"));
        assertThat(created.replayed()).isFalse();
        assertThat(created.document().creationInfo().operationType()).isEqualTo(CvOperationType.CREATE_CONTENT);

        List<Map<String, Object>> cols = (List<Map<String, Object>>) content.get("content");
        Map<String, Object> avatar = (Map<String, Object>) ((List<Object>) cols.get(0).get("content")).get(0);
        ((Map<String, Object>) avatar.get("attrs")).put("assetId", "other-users-asset");

        assertThatThrownBy(() -> service.createFromContent(new CreateFromContentCommand(
                "user-1", "Bad Asset CV", "modern-1", "vi", 1, content, null)))
                .isInstanceOf(CvAssetInvalidException.class);
    }

    @Test
    @DisplayName("Should upload avatar without modifying document version and stream media across owner's docs")
    @SuppressWarnings("unchecked")
    void should_upload_avatar_without_bumping_version_and_serve_media_for_same_owner() throws IOException {
        CvCreateResult doc1 = service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-1", "vi", "Doc 1", null));
        CvCreateResult doc2 = service.duplicateDocument(new DuplicateCvDocumentCommand(
                "user-1", doc1.document().id(), 1, "Doc 2", null));
        CvCreateResult otherUserDoc = service.createFromTemplate(new CreateFromTemplateCommand(
                "user-2", "modern-1", "vi", "Other User Doc", null));

        byte[] png = encodePng(80, 80);
        CvAsset uploaded = service.uploadAvatar(new UploadCvAvatarCommand(
                "user-1", doc1.document().id(),
                new FilePayload("photo.png", "image/png", png.length, png)));

        // Document version must remain 1 (avatar upload does NOT modify cv_documents)
        CvDocumentResult reloadedDoc1 = service.getDocument("user-1", doc1.document().id());
        assertThat(reloadedDoc1.document().version()).isEqualTo(1);
        assertThat(reloadedDoc1.assets()).isEmpty();

        // Same owner can retrieve the uploaded avatar via doc1 (unsaved) or doc2 (duplicated)
        CvMediaData fromDoc1 = service.getMedia("user-1", doc1.document().id(), uploaded.id());
        CvMediaData fromDoc2 = service.getMedia("user-1", doc2.document().id(), uploaded.id());
        assertThat(fromDoc1.content()).isEqualTo(png);
        assertThat(fromDoc2.content()).isEqualTo(png);
        assertThat(fromDoc1.mimeType()).isEqualTo("image/png");

        // Cross-owner access is blocked
        assertThatThrownBy(() -> service.getMedia("user-2", otherUserDoc.document().id(), uploaded.id()))
                .isInstanceOf(CvDocumentNotFoundException.class);

        // Save doc1 referencing the uploaded avatar and verify assets are returned
        Map<String, Object> updatedContent = CvContentCopySupport.deepMutableMap(reloadedDoc1.document().content());
        List<Map<String, Object>> cols = (List<Map<String, Object>>) updatedContent.get("content");
        Map<String, Object> avatar = (Map<String, Object>) ((List<Object>) cols.get(0).get("content")).get(0);
        ((Map<String, Object>) avatar.get("attrs")).put("assetId", uploaded.id());

        CvDocumentResult savedWithAvatar = service.updateDocument(new UpdateCvDocumentCommand(
                "user-1", doc1.document().id(), 1, "Doc 1", "modern-1", "vi", 1, updatedContent));
        assertThat(savedWithAvatar.assets()).containsExactly(uploaded);
    }

    @Test
    @DisplayName("Should list active documents paginated for owner and reject invalid pagination")
    void should_list_paginated_active_documents() {
        CvCreateResult d1 = service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-1", "vi", "CV 1", null));
        service.createFromTemplate(new CreateFromTemplateCommand(
                "user-1", "modern-2", "en", "CV 2", null));
        service.createFromTemplate(new CreateFromTemplateCommand(
                "user-2", "modern-1", "vi", "Other CV", null));
        service.deleteDocument(new DeleteCvDocumentCommand("user-1", d1.document().id(), 1));

        CvPage<CvDocumentSummary> page = service.listDocuments("user-1", 0, 10);
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.items()).extracting(CvDocumentSummary::title).containsExactly("CV 2");

        assertThatThrownBy(() -> service.listDocuments("user-1", -1, 10))
                .isInstanceOf(CvValidationException.class);
    }

    private static byte[] encodePng(int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    private static class InMemoryCvTemplateSeedPort implements CvTemplateSeedPort {
        private final CvTemplateCatalog catalog;
        private final Map<String, Map<String, String>> sectionLabels;
        private final Map<String, Map<String, Object>> seeds;

        InMemoryCvTemplateSeedPort(CvTemplateCatalog catalog,
                                   Map<String, Map<String, String>> sectionLabels,
                                   Map<String, Map<String, Object>> seeds) {
            this.catalog = catalog;
            this.sectionLabels = sectionLabels;
            this.seeds = seeds;
        }

        @SuppressWarnings("unchecked")
        static InMemoryCvTemplateSeedPort fromResource() throws IOException {
            try (InputStream is = InMemoryCvTemplateSeedPort.class.getResourceAsStream("/cv-editor-template-seeds.json")) {
                Map<String, Object> raw = OBJECT_MAPPER.readValue(is, new TypeReference<>() {});
                int schemaVersion = ((Number) raw.get("schemaVersion")).intValue();
                List<Map<String, Object>> rawCatalog = (List<Map<String, Object>>) raw.get("catalog");
                List<CvTemplateItem> items = rawCatalog.stream().map(m -> {
                    Map<String, Object> d = (Map<String, Object>) m.get("defaultDesign");
                    CvDesign design = new CvDesign(
                            (String) d.get("fontFamily"),
                            ((Number) d.get("fontSizePx")).intValue(),
                            ((Number) d.get("lineHeight")).doubleValue(),
                            (String) d.get("accentColor"),
                            ((Number) d.get("sectionSpacingPx")).intValue()
                    );
                    return new CvTemplateItem(
                            (String) m.get("id"),
                            (String) m.get("name"),
                            (String) m.get("previewAssetKey"),
                            (List<String>) m.get("supportedLocales"),
                            design
                    );
                }).toList();
                return new InMemoryCvTemplateSeedPort(
                        new CvTemplateCatalog(schemaVersion, items),
                        (Map<String, Map<String, String>>) raw.get("sectionLabels"),
                        (Map<String, Map<String, Object>>) raw.get("seeds")
                );
            }
        }

        @Override
        public CvTemplateCatalog getCatalog() {
            return catalog;
        }

        @Override
        public Optional<CvTemplateItem> findTemplateById(String templateId) {
            return catalog.templates().stream().filter(t -> t.id().equals(templateId)).findFirst();
        }

        @Override
        public Optional<Map<String, Object>> findSeedContent(String templateId) {
            return Optional.ofNullable(seeds.get(templateId));
        }

        @Override
        public Map<String, String> getSectionLabels(String locale) {
            return sectionLabels.getOrDefault(locale, Map.of());
        }
    }

    private static class InMemoryCvDocumentPersistencePort implements CvDocumentPersistencePort {
        private final Map<String, CvDocument> store = new HashMap<>();

        @Override
        public Optional<CvDocument> findByOwnerIdAndClientRequestId(String ownerId, String clientRequestId) {
            return store.values().stream()
                    .filter(d -> ownerId.equals(d.ownerId()))
                    .filter(d -> d.creationInfo() != null && clientRequestId.equals(d.creationInfo().clientRequestId()))
                    .findFirst();
        }

        @Override
        public IdempotentInsertResult insertIdempotent(CvDocument document) {
            String reqId = document.creationInfo() != null ? document.creationInfo().clientRequestId() : null;
            if (reqId != null) {
                Optional<CvDocument> existing = findByOwnerIdAndClientRequestId(document.ownerId(), reqId);
                if (existing.isPresent()) {
                    return new IdempotentInsertResult(existing.get(), false);
                }
            }
            store.put(document.id(), document);
            return new IdempotentInsertResult(document, true);
        }

        @Override
        public Optional<CvDocument> findActiveByOwnerIdAndId(String ownerId, String id) {
            CvDocument doc = store.get(id);
            if (doc == null || doc.deleted() || !ownerId.equals(doc.ownerId())) {
                return Optional.empty();
            }
            return Optional.of(doc);
        }

        @Override
        public CvPage<CvDocumentSummary> findActivePageByOwnerId(String ownerId, int page, int size) {
            List<CvDocumentSummary> all = store.values().stream()
                    .filter(d -> !d.deleted() && ownerId.equals(d.ownerId()))
                    .sorted(Comparator.comparing(CvDocument::updatedAt).reversed())
                    .map(CvDocument::toSummary)
                    .toList();
            int from = Math.min(page * size, all.size());
            int to = Math.min(from + size, all.size());
            int totalPages = (int) Math.ceil((double) all.size() / size);
            return new CvPage<>(all.subList(from, to), page, size, all.size(), totalPages);
        }

        @Override
        public Optional<CvDocument> updateIfVersionMatches(CvDocument document, int expectedVersion) {
            CvDocument current = store.get(document.id());
            if (current == null || current.deleted()
                    || !document.ownerId().equals(current.ownerId())
                    || current.version() != expectedVersion) {
                return Optional.empty();
            }
            store.put(document.id(), document);
            return Optional.of(document);
        }

        @Override
        public boolean softDeleteIfVersionMatches(String ownerId, String id, int expectedVersion, Instant deletedAt) {
            CvDocument current = store.get(id);
            if (current == null || current.deleted()
                    || !ownerId.equals(current.ownerId())
                    || current.version() != expectedVersion) {
                return false;
            }
            CvDocument deleted = new CvDocument(
                    current.id(), current.ownerId(), current.title(), current.templateId(),
                    current.locale(), current.schemaVersion(), current.version(),
                    current.content(), current.referencedAssetIds(), current.creationInfo(),
                    true, current.createdAt(), deletedAt, deletedAt
            );
            store.put(id, deleted);
            return true;
        }
    }

    private static class InMemoryCvAssetPersistencePort implements CvAssetPersistencePort {
        private final Map<String, CvAsset> assets = new HashMap<>();

        @Override
        public CvAsset save(CvAsset asset) {
            assets.put(asset.id(), asset);
            return asset;
        }

        @Override
        public Optional<CvAsset> findByOwnerIdAndId(String ownerId, String id) {
            CvAsset asset = assets.get(id);
            return (asset != null && ownerId.equals(asset.ownerId())) ? Optional.of(asset) : Optional.empty();
        }

        @Override
        public List<CvAsset> findAllByOwnerIdAndIdIn(String ownerId, Collection<String> ids) {
            return ids.stream()
                    .map(id -> findByOwnerIdAndId(ownerId, id))
                    .flatMap(Optional::stream)
                    .toList();
        }
    }

    private static class FakeCvAssetStoragePort implements CvAssetStoragePort {
        private final Map<String, CvMediaData> storage = new HashMap<>();

        @Override
        public CvStoredAssetUpload uploadOriginalImage(FilePayload file, String ownerId, String assetId) {
            String key = "cv-avatars/" + ownerId + "/" + assetId;
            storage.put(key, new CvMediaData(file.content(), file.contentType()));
            return new CvStoredAssetUpload("CLOUDINARY", key, "image", file.contentType(), 0, 0, file.sizeBytes());
        }

        @Override
        public CvMediaData downloadBytes(String storageKey, String resourceType) {
            return storage.get(storageKey);
        }
    }
}
