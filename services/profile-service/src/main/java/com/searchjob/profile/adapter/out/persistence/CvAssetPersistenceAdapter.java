package com.searchjob.profile.adapter.out.persistence;

import com.searchjob.profile.adapter.out.persistence.document.CvAssetEntity;
import com.searchjob.profile.application.port.out.CvAssetPersistencePort;
import com.searchjob.profile.domain.exception.CvServiceUnavailableException;
import com.searchjob.profile.domain.model.cv.CvAsset;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * MongoDB adapter implementing {@link CvAssetPersistencePort} on the {@code cv_assets} collection.
 */
@Component
public class CvAssetPersistenceAdapter implements CvAssetPersistencePort {

    private final MongoTemplate mongoTemplate;

    @Autowired
    public CvAssetPersistenceAdapter(ObjectProvider<MongoTemplate> mongoTemplateProvider) {
        this.mongoTemplate = mongoTemplateProvider.getIfAvailable();
    }

    public CvAssetPersistenceAdapter(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public CvAsset save(CvAsset asset) {
        CvAssetEntity entity = toEntity(asset);
        CvAssetEntity saved = requireMongoTemplate().save(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<CvAsset> findByOwnerIdAndId(String ownerId, String id) {
        if (isBlank(ownerId) || isBlank(id) || !ObjectId.isValid(id)) {
            return Optional.empty();
        }
        Query query = Query.query(Criteria.where("_id").is(new ObjectId(id))
                .and("ownerId").is(ownerId));
        CvAssetEntity entity = requireMongoTemplate().findOne(query, CvAssetEntity.class);
        return Optional.ofNullable(entity).map(this::toDomain);
    }

    @Override
    public List<CvAsset> findAllByOwnerIdAndIdIn(String ownerId, Collection<String> ids) {
        if (isBlank(ownerId) || ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<ObjectId> objectIds = ids.stream()
                .filter(id -> !isBlank(id) && ObjectId.isValid(id))
                .distinct()
                .map(ObjectId::new)
                .toList();
        if (objectIds.isEmpty()) {
            return List.of();
        }
        Query query = Query.query(Criteria.where("ownerId").is(ownerId)
                .and("_id").in(objectIds));
        return requireMongoTemplate().find(query, CvAssetEntity.class).stream()
                .map(this::toDomain)
                .toList();
    }

    private MongoTemplate requireMongoTemplate() {
        if (mongoTemplate == null) {
            throw new CvServiceUnavailableException("MongoDB persistence is unavailable");
        }
        return mongoTemplate;
    }

    private static CvAssetEntity toEntity(CvAsset domain) {
        CvAssetEntity entity = new CvAssetEntity();
        entity.setId(resolveObjectIdHex(domain.id()));
        entity.setOwnerId(domain.ownerId());
        entity.setKind(domain.kind());
        entity.setStorageProvider(domain.storageProvider());
        entity.setStorageKey(domain.storageKey());
        entity.setResourceType(domain.resourceType());
        entity.setMimeType(domain.mimeType());
        entity.setWidth(domain.width());
        entity.setHeight(domain.height());
        entity.setSizeBytes(domain.sizeBytes());
        entity.setCreatedAt(domain.createdAt());
        return entity;
    }

    private CvAsset toDomain(CvAssetEntity entity) {
        return new CvAsset(
                entity.getId(),
                entity.getOwnerId(),
                entity.getKind(),
                entity.getStorageProvider(),
                entity.getStorageKey(),
                entity.getResourceType(),
                entity.getMimeType(),
                entity.getWidth(),
                entity.getHeight(),
                entity.getSizeBytes(),
                entity.getCreatedAt()
        );
    }

    private static String resolveObjectIdHex(String id) {
        if (!isBlank(id) && ObjectId.isValid(id)) {
            return id;
        }
        return new ObjectId().toHexString();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
