package com.searchjob.profile.adapter.out.persistence;

import com.mongodb.client.result.UpdateResult;
import com.searchjob.profile.adapter.out.persistence.document.CvDocumentEntity;
import com.searchjob.profile.adapter.out.persistence.document.CvDocumentEntity.CreationDocument;
import com.searchjob.profile.application.port.out.CvDocumentPersistencePort.IdempotentInsertResult;
import com.searchjob.profile.domain.model.cv.CvCreationInfo;
import com.searchjob.profile.domain.model.cv.CvDocument;
import com.searchjob.profile.domain.model.cv.CvDocumentSummary;
import com.searchjob.profile.domain.model.cv.CvOperationType;
import com.searchjob.profile.domain.model.cv.CvPage;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CvDocumentPersistenceAdapterTest {

    @Mock
    private MongoTemplate mongoTemplate;

    private CvDocumentPersistenceAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new CvDocumentPersistenceAdapter(mongoTemplate);
    }

    @Test
    @DisplayName("Should assign 24-hex ObjectId, store BSON Document without _class, and return inserted=true")
    void should_insert_with_generated_object_id_and_bson_content() {
        String uuidId = UUID.randomUUID().toString();
        String sourceDocHex = new ObjectId().toHexString();
        String assetHex = new ObjectId().toHexString();
        Instant now = Instant.parse("2026-10-20T10:00:00Z");

        CvDocument domain = new CvDocument(
                uuidId,
                "user-1",
                "Backend CV",
                "modern-1",
                "vi",
                1,
                1,
                sampleContent("modern-1", "vi", assetHex),
                List.of(assetHex),
                new CvCreationInfo(CvOperationType.DUPLICATE, sourceDocHex, 2, "req-123", "hash-abc"),
                false,
                now,
                now,
                null
        );

        when(mongoTemplate.insert(any(CvDocumentEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        IdempotentInsertResult result = adapter.insertIdempotent(domain);

        ArgumentCaptor<CvDocumentEntity> captor = ArgumentCaptor.forClass(CvDocumentEntity.class);
        verify(mongoTemplate).insert(captor.capture());

        CvDocumentEntity persisted = captor.getValue();
        assertThat(ObjectId.isValid(persisted.getId())).isTrue();
        assertThat(persisted.getId()).isNotEqualTo(uuidId);
        assertThat(persisted.getContent()).isInstanceOf(Document.class);
        assertThat(containsClassKey(persisted.getContent())).isFalse();
        assertThat(persisted.getCreation().getOperation()).isEqualTo("duplicate");
        assertThat(persisted.getCreation().getSourceDocumentId()).isEqualTo(new ObjectId(sourceDocHex));
        assertThat(persisted.getCreation().getSourceVersion()).isEqualTo(2);

        assertThat(result.inserted()).isTrue();
        assertThat(result.document().id()).isEqualTo(persisted.getId());
        assertThat(result.document().templateId()).isEqualTo("modern-1");
        assertThat(result.document().locale()).isEqualTo("vi");
        assertThat(result.document().referencedAssetIds()).containsExactly(assetHex);
        assertThat(result.document().creationInfo().operationType()).isEqualTo(CvOperationType.DUPLICATE);
        assertThat(result.document().creationInfo().sourceDocumentId()).isEqualTo(sourceDocHex);
    }

    @Test
    @DisplayName("Should return existing document (including deleted) with inserted=false on DuplicateKeyException")
    void should_return_existing_on_duplicate_key_exception() {
        String existingId = new ObjectId().toHexString();
        Instant created = Instant.parse("2026-10-20T10:00:00Z");
        Instant deleted = Instant.parse("2026-10-20T11:00:00Z");

        CvDocumentEntity existingEntity = entityWith(existingId, "user-1", "My CV", 1, "modern-1", "en", created, deleted);
        existingEntity.setCreation(creationDoc("req-1", "hash-1", "create-template", null, null));

        CvDocument incoming = new CvDocument(
                UUID.randomUUID().toString(),
                "user-1",
                "My CV",
                "modern-1",
                "en",
                1,
                1,
                sampleContent("modern-1", "en", null),
                List.of(),
                new CvCreationInfo(CvOperationType.CREATE_TEMPLATE, null, null, "req-1", "hash-1"),
                false,
                created,
                created,
                null
        );

        when(mongoTemplate.insert(any(CvDocumentEntity.class))).thenThrow(new DuplicateKeyException("dup"));
        when(mongoTemplate.findOne(any(Query.class), eq(CvDocumentEntity.class))).thenReturn(existingEntity);

        IdempotentInsertResult result = adapter.insertIdempotent(incoming);

        assertThat(result.inserted()).isFalse();
        assertThat(result.document().id()).isEqualTo(existingId);
        assertThat(result.document().deleted()).isTrue();
        assertThat(result.document().deletedAt()).isEqualTo(deleted);
    }

    @Test
    @DisplayName("Should rethrow DuplicateKeyException when clientRequestId is missing")
    void should_rethrow_duplicate_key_when_client_request_id_missing() {
        CvDocument incoming = new CvDocument(
                new ObjectId().toHexString(),
                "user-1",
                "My CV",
                "modern-1",
                "vi",
                1,
                1,
                sampleContent("modern-1", "vi", null),
                List.of(),
                new CvCreationInfo(CvOperationType.CREATE_CONTENT, null, null, null, "hash-1"),
                false,
                Instant.now(),
                Instant.now(),
                null
        );

        when(mongoTemplate.insert(any(CvDocumentEntity.class))).thenThrow(new DuplicateKeyException("dup"));

        assertThatThrownBy(() -> adapter.insertIdempotent(incoming))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("Should return empty cleanly when findActiveByOwnerIdAndId receives invalid ObjectId")
    void should_return_empty_when_find_active_given_invalid_object_id() {
        Optional<CvDocument> result = adapter.findActiveByOwnerIdAndId("user-1", "not-an-object-id");

        assertThat(result).isEmpty();
        verifyNoInteractions(mongoTemplate);
    }

    @Test
    @DisplayName("Should query active document by ObjectId, ownerId, and deletedAt=null")
    void should_find_active_document_by_owner_and_id() {
        String hexId = new ObjectId().toHexString();
        Instant now = Instant.parse("2026-10-20T12:00:00Z");
        CvDocumentEntity entity = entityWith(hexId, "user-1", "CV 1", 3, "modern-2", "ja", now, null);

        when(mongoTemplate.findOne(any(Query.class), eq(CvDocumentEntity.class))).thenReturn(entity);

        Optional<CvDocument> found = adapter.findActiveByOwnerIdAndId("user-1", hexId);

        assertThat(found).isPresent();
        assertThat(found.get().id()).isEqualTo(hexId);
        assertThat(found.get().templateId()).isEqualTo("modern-2");
        assertThat(found.get().locale()).isEqualTo("ja");
        assertThat(found.get().version()).isEqualTo(3);

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).findOne(queryCaptor.capture(), eq(CvDocumentEntity.class));
        Document queryObj = queryCaptor.getValue().getQueryObject();
        assertThat(queryObj.get("_id")).isEqualTo(new ObjectId(hexId));
        assertThat(queryObj.get("ownerId")).isEqualTo("user-1");
        assertThat(queryObj.containsKey("deletedAt")).isTrue();
        assertThat(queryObj.get("deletedAt")).isNull();
    }

    @Test
    @DisplayName("Should return paginated active summaries sorted by updatedAt DESC, _id DESC")
    void should_find_active_page_by_owner_id() {
        String id1 = new ObjectId().toHexString();
        String id2 = new ObjectId().toHexString();
        Instant t1 = Instant.parse("2026-10-20T12:00:00Z");
        Instant t2 = Instant.parse("2026-10-20T11:00:00Z");

        CvDocumentEntity e1 = entityWith(id1, "user-1", "CV A", 2, "modern-1", "vi", t1, null);
        CvDocumentEntity e2 = entityWith(id2, "user-1", "CV B", 1, "modern-3", "en", t2, null);

        when(mongoTemplate.count(any(Query.class), eq(CvDocumentEntity.class))).thenReturn(5L);
        when(mongoTemplate.find(any(Query.class), eq(CvDocumentEntity.class))).thenReturn(List.of(e1, e2));

        CvPage<CvDocumentSummary> page = adapter.findActivePageByOwnerId("user-1", 1, 2);

        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(2);
        assertThat(page.totalElements()).isEqualTo(5L);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.items()).hasSize(2);
        assertThat(page.items().get(0).templateId()).isEqualTo("modern-1");
        assertThat(page.items().get(0).locale()).isEqualTo("vi");
        assertThat(page.items().get(1).templateId()).isEqualTo("modern-3");

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).find(queryCaptor.capture(), eq(CvDocumentEntity.class));
        Query findQuery = queryCaptor.getValue();
        assertThat(findQuery.getSkip()).isEqualTo(2L);
        assertThat(findQuery.getLimit()).isEqualTo(2);
        assertThat(findQuery.getSortObject().get("updatedAt")).isEqualTo(-1);
        assertThat(findQuery.getSortObject().get("_id")).isEqualTo(-1);
    }

    @Test
    @DisplayName("Should atomically update via findAndModify when expectedVersion matches without overwriting creation or createdAt")
    void should_update_atomically_if_version_matches() {
        String hexId = new ObjectId().toHexString();
        Instant createdAt = Instant.parse("2026-10-20T09:00:00Z");
        Instant updatedAt = Instant.parse("2026-10-20T13:00:00Z");

        CvDocument toUpdate = new CvDocument(
                hexId,
                "user-1",
                "Updated Title",
                "modern-1",
                "en",
                1,
                3,
                sampleContent("modern-1", "en", null),
                List.of(),
                new CvCreationInfo(CvOperationType.CREATE_TEMPLATE, null, null, "req-1", "hash-1"),
                false,
                createdAt,
                updatedAt,
                null
        );

        CvDocumentEntity updatedEntity = entityWith(hexId, "user-1", "Updated Title", 3, "modern-1", "en", updatedAt, null);
        updatedEntity.setCreatedAt(createdAt);

        when(mongoTemplate.findAndModify(
                any(Query.class),
                any(Update.class),
                any(FindAndModifyOptions.class),
                eq(CvDocumentEntity.class)
        )).thenReturn(updatedEntity);

        Optional<CvDocument> result = adapter.updateIfVersionMatches(toUpdate, 2);

        assertThat(result).isPresent();
        assertThat(result.get().version()).isEqualTo(3);
        assertThat(result.get().title()).isEqualTo("Updated Title");

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> updateCaptor = ArgumentCaptor.forClass(Update.class);
        ArgumentCaptor<FindAndModifyOptions> optsCaptor = ArgumentCaptor.forClass(FindAndModifyOptions.class);

        verify(mongoTemplate).findAndModify(
                queryCaptor.capture(),
                updateCaptor.capture(),
                optsCaptor.capture(),
                eq(CvDocumentEntity.class)
        );

        Document queryObj = queryCaptor.getValue().getQueryObject();
        assertThat(queryObj.get("_id")).isEqualTo(new ObjectId(hexId));
        assertThat(queryObj.get("ownerId")).isEqualTo("user-1");
        assertThat(queryObj.get("version")).isEqualTo(2);
        assertThat(queryObj.get("deletedAt")).isNull();

        Document updateObj = updateCaptor.getValue().getUpdateObject();
        Document setDoc = updateObj.get("$set", Document.class);
        Document incDoc = updateObj.get("$inc", Document.class);
        assertThat(setDoc.getString("title")).isEqualTo("Updated Title");
        assertThat(setDoc.getInteger("schemaVersion")).isEqualTo(1);
        assertThat(setDoc.get("content")).isInstanceOf(Document.class);
        assertThat(containsClassKey(setDoc.get("content"))).isFalse();
        assertThat(setDoc).doesNotContainKeys("creation", "createdAt");
        assertThat(incDoc.getInteger("version")).isEqualTo(1);
        assertThat(optsCaptor.getValue().isReturnNew()).isTrue();
    }

    @Test
    @DisplayName("Should atomically soft-delete via updateFirst and return modifiedCount > 0")
    void should_soft_delete_if_version_matches() {
        String hexId = new ObjectId().toHexString();
        Instant deletedAt = Instant.parse("2026-10-20T14:00:00Z");
        UpdateResult updateResult = mock(UpdateResult.class);
        when(updateResult.getModifiedCount()).thenReturn(1L);
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(CvDocumentEntity.class)))
                .thenReturn(updateResult);

        boolean deleted = adapter.softDeleteIfVersionMatches("user-1", hexId, 4, deletedAt);

        assertThat(deleted).isTrue();
        assertThat(adapter.softDeleteIfVersionMatches("user-1", "bad-id", 4, deletedAt)).isFalse();

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> updateCaptor = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate).updateFirst(queryCaptor.capture(), updateCaptor.capture(), eq(CvDocumentEntity.class));

        assertThat(queryCaptor.getValue().getQueryObject().get("version")).isEqualTo(4);
        Document updateObj = updateCaptor.getValue().getUpdateObject();
        assertThat(updateObj.get("$set", Document.class).get("deletedAt")).isEqualTo(deletedAt);
        assertThat(updateObj.get("$inc", Document.class).getInteger("version")).isEqualTo(1);
    }

    private static Map<String, Object> sampleContent(String templateId, String locale, String assetId) {
        return Map.of(
                "type", "doc",
                "attrs", Map.of("templateId", templateId, "locale", locale),
                "content", List.of(
                        Map.of(
                                "type", "cvColumn",
                                "attrs", Map.of("id", UUID.randomUUID().toString(), "role", "main"),
                                "content", assetId == null ? List.of() : List.of(
                                        Map.of(
                                                "type", "cvAvatar",
                                                "attrs", Map.of("id", UUID.randomUUID().toString(), "assetId", assetId)
                                        )
                                )
                        )
                )
        );
    }

    private static CvDocumentEntity entityWith(
            String id,
            String ownerId,
            String title,
            int version,
            String templateId,
            String locale,
            Instant updatedAt,
            Instant deletedAt
    ) {
        CvDocumentEntity entity = new CvDocumentEntity();
        entity.setId(id);
        entity.setOwnerId(ownerId);
        entity.setTitle(title);
        entity.setSchemaVersion(1);
        entity.setVersion(version);
        entity.setContent(new Document("type", "doc")
                .append("attrs", new Document("templateId", templateId).append("locale", locale)));
        entity.setCreatedAt(updatedAt);
        entity.setUpdatedAt(updatedAt);
        entity.setDeletedAt(deletedAt);
        return entity;
    }

    private static CreationDocument creationDoc(
            String clientRequestId,
            String requestHash,
            String operation,
            ObjectId sourceDocId,
            Integer sourceVersion
    ) {
        CreationDocument doc = new CreationDocument();
        doc.setClientRequestId(clientRequestId);
        doc.setRequestHash(requestHash);
        doc.setOperation(operation);
        doc.setSourceDocumentId(sourceDocId);
        doc.setSourceVersion(sourceVersion);
        return doc;
    }

    private static boolean containsClassKey(Object value) {
        if (value instanceof Map<?, ?> map) {
            if (map.containsKey("_class")) {
                return true;
            }
            for (Object v : map.values()) {
                if (containsClassKey(v)) {
                    return true;
                }
            }
        } else if (value instanceof List<?> list) {
            for (Object item : list) {
                if (containsClassKey(item)) {
                    return true;
                }
            }
        }
        return false;
    }
}
