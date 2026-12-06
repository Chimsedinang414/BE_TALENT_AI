package com.searchjob.profile.adapter.out.persistence;

import com.searchjob.profile.adapter.out.persistence.document.CvAssetEntity;
import com.searchjob.profile.domain.model.cv.CvAsset;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CvAssetPersistenceAdapterTest {

    @Mock
    private MongoTemplate mongoTemplate;

    private CvAssetPersistenceAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new CvAssetPersistenceAdapter(mongoTemplate);
    }

    @Test
    @DisplayName("Should replace UUID id with 24-hex ObjectId on save and return persisted id")
    void should_replace_uuid_with_object_id_on_save() {
        String uuid = UUID.randomUUID().toString();
        Instant now = Instant.parse("2026-10-20T10:00:00Z");
        CvAsset incoming = new CvAsset(
                uuid,
                "user-1",
                "AVATAR",
                "CLOUDINARY",
                "searchjob/cv-assets/user-1/avatar_1",
                "image",
                "image/png",
                512,
                512,
                20480L,
                now
        );

        when(mongoTemplate.save(any(CvAssetEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        CvAsset saved = adapter.save(incoming);

        assertThat(ObjectId.isValid(saved.id())).isTrue();
        assertThat(saved.id()).isNotEqualTo(uuid);
        assertThat(saved.ownerId()).isEqualTo("user-1");
        assertThat(saved.storageKey()).isEqualTo("searchjob/cv-assets/user-1/avatar_1");
    }

    @Test
    @DisplayName("Should preserve valid 24-hex ObjectId on save")
    void should_preserve_valid_object_id_on_save() {
        String hexId = new ObjectId().toHexString();
        CvAsset incoming = new CvAsset(
                hexId,
                "user-1",
                "AVATAR",
                "CLOUDINARY",
                "searchjob/cv-assets/user-1/avatar_2",
                "image",
                "image/jpeg",
                400,
                400,
                15000L,
                Instant.now()
        );

        when(mongoTemplate.save(any(CvAssetEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        CvAsset saved = adapter.save(incoming);

        assertThat(saved.id()).isEqualTo(hexId);
    }

    @Test
    @DisplayName("Should return empty when findByOwnerIdAndId receives invalid ObjectId")
    void should_return_empty_for_invalid_asset_id() {
        Optional<CvAsset> result = adapter.findByOwnerIdAndId("user-1", "invalid-id");

        assertThat(result).isEmpty();
        verifyNoInteractions(mongoTemplate);
    }

    @Test
    @DisplayName("Should find asset by ownerId and ObjectId")
    void should_find_asset_by_owner_and_id() {
        String hexId = new ObjectId().toHexString();
        CvAssetEntity entity = new CvAssetEntity();
        entity.setId(hexId);
        entity.setOwnerId("user-1");
        entity.setKind("AVATAR");
        entity.setStorageProvider("CLOUDINARY");
        entity.setStorageKey("searchjob/cv-assets/user-1/abc");
        entity.setResourceType("image");
        entity.setMimeType("image/webp");
        entity.setWidth(300);
        entity.setHeight(300);
        entity.setSizeBytes(9000L);
        entity.setCreatedAt(Instant.now());

        when(mongoTemplate.findOne(any(Query.class), eq(CvAssetEntity.class))).thenReturn(entity);

        Optional<CvAsset> found = adapter.findByOwnerIdAndId("user-1", hexId);

        assertThat(found).isPresent();
        assertThat(found.get().id()).isEqualTo(hexId);
        assertThat(found.get().mimeType()).isEqualTo("image/webp");

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).findOne(queryCaptor.capture(), eq(CvAssetEntity.class));
        assertThat(queryCaptor.getValue().getQueryObject().get("_id")).isEqualTo(new ObjectId(hexId));
    }

    @Test
    @DisplayName("Should filter valid ObjectIds and query findAllByOwnerIdAndIdIn")
    void should_find_all_assets_by_owner_and_valid_ids() {
        String hex1 = new ObjectId().toHexString();
        String hex2 = new ObjectId().toHexString();

        CvAssetEntity entity1 = new CvAssetEntity();
        entity1.setId(hex1);
        entity1.setOwnerId("user-1");
        entity1.setKind("AVATAR");
        entity1.setStorageProvider("CLOUDINARY");
        entity1.setStorageKey("key-1");
        entity1.setResourceType("image");
        entity1.setMimeType("image/png");

        when(mongoTemplate.find(any(Query.class), eq(CvAssetEntity.class))).thenReturn(List.of(entity1));

        List<CvAsset> assets = adapter.findAllByOwnerIdAndIdIn("user-1", List.of(hex1, "not-valid", hex2, hex1));

        assertThat(assets).hasSize(1);
        assertThat(assets.get(0).id()).isEqualTo(hex1);

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).find(queryCaptor.capture(), eq(CvAssetEntity.class));
        Document queryObj = queryCaptor.getValue().getQueryObject();
        Document inDoc = queryObj.get("_id", Document.class);
        List<ObjectId> inValues = inDoc.getList("$in", ObjectId.class);
        assertThat(inValues).containsExactlyInAnyOrder(new ObjectId(hex1), new ObjectId(hex2));

        assertThat(adapter.findAllByOwnerIdAndIdIn("user-1", List.of("bad-only"))).isEmpty();
    }
}
