package com.searchjob.profile.adapter.out.persistence;

import com.mongodb.client.result.UpdateResult;
import com.searchjob.profile.adapter.out.persistence.document.CvDocumentEntity;
import com.searchjob.profile.adapter.out.persistence.document.CvDocumentEntity.CreationDocument;
import com.searchjob.profile.application.port.out.CvDocumentPersistencePort;
import com.searchjob.profile.domain.exception.CvServiceUnavailableException;
import com.searchjob.profile.domain.model.cv.CvCreationInfo;
import com.searchjob.profile.domain.model.cv.CvDocument;
import com.searchjob.profile.domain.model.cv.CvDocumentSummary;
import com.searchjob.profile.domain.model.cv.CvOperationType;
import com.searchjob.profile.domain.model.cv.CvPage;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * MongoDB adapter implementing {@link CvDocumentPersistencePort} with idempotent inserts and atomic CAS updates.
 */
@Component
public class CvDocumentPersistenceAdapter implements CvDocumentPersistencePort {

    private static final String OP_CREATE_TEMPLATE = "create-template";
    private static final String OP_CREATE_CONTENT = "create-content";
    private static final String OP_DUPLICATE = "duplicate";

    private final MongoTemplate mongoTemplate;

    @Autowired
    public CvDocumentPersistenceAdapter(ObjectProvider<MongoTemplate> mongoTemplateProvider) {
        this.mongoTemplate = mongoTemplateProvider.getIfAvailable();
    }

    public CvDocumentPersistenceAdapter(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public Optional<CvDocument> findByOwnerIdAndClientRequestId(String ownerId, String clientRequestId) {
        if (isBlank(ownerId) || isBlank(clientRequestId)) {
            return Optional.empty();
        }
        Query query = Query.query(Criteria.where("ownerId").is(ownerId)
                .and("creation.clientRequestId").is(clientRequestId));
        CvDocumentEntity entity = requireMongoTemplate().findOne(query, CvDocumentEntity.class);
        return Optional.ofNullable(entity).map(this::toDomain);
    }

    @Override
    public IdempotentInsertResult insertIdempotent(CvDocument document) {
        CvDocumentEntity entity = toEntity(document);
        MongoTemplate template = requireMongoTemplate();
        try {
            CvDocumentEntity inserted = template.insert(entity);
            return new IdempotentInsertResult(toDomain(inserted), true);
        } catch (DuplicateKeyException ex) {
            String clientRequestId = document.creationInfo() != null
                    ? document.creationInfo().clientRequestId()
                    : null;
            if (!isBlank(clientRequestId)) {
                Optional<CvDocument> existing = findByOwnerIdAndClientRequestId(document.ownerId(), clientRequestId);
                if (existing.isPresent()) {
                    return new IdempotentInsertResult(existing.get(), false);
                }
            }
            throw ex;
        }
    }

    @Override
    public Optional<CvDocument> findActiveByOwnerIdAndId(String ownerId, String id) {
        if (isBlank(ownerId) || isBlank(id) || !ObjectId.isValid(id)) {
            return Optional.empty();
        }
        Query query = Query.query(Criteria.where("_id").is(new ObjectId(id))
                .and("ownerId").is(ownerId)
                .and("deletedAt").is(null));
        CvDocumentEntity entity = requireMongoTemplate().findOne(query, CvDocumentEntity.class);
        return Optional.ofNullable(entity).map(this::toDomain);
    }

    @Override
    public CvPage<CvDocumentSummary> findActivePageByOwnerId(String ownerId, int page, int size) {
        if (isBlank(ownerId)) {
            return new CvPage<>(List.of(), Math.max(page, 0), Math.max(size, 1), 0L, 0);
        }
        int safePage = Math.max(page, 0);
        int safeSize = Math.max(size, 1);

        Criteria criteria = Criteria.where("ownerId").is(ownerId).and("deletedAt").is(null);
        MongoTemplate template = requireMongoTemplate();
        long total = template.count(Query.query(criteria), CvDocumentEntity.class);
        if (total == 0L) {
            return new CvPage<>(List.of(), safePage, safeSize, 0L, 0);
        }

        Query query = Query.query(criteria)
                .with(Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("_id")))
                .skip((long) safePage * safeSize)
                .limit(safeSize);
        query.fields().include(
                "_id",
                "ownerId",
                "title",
                "schemaVersion",
                "version",
                "content.attrs.templateId",
                "content.attrs.locale",
                "createdAt",
                "updatedAt"
        );

        List<CvDocumentSummary> summaries = template.find(query, CvDocumentEntity.class).stream()
                .map(this::toSummary)
                .toList();
        int totalPages = (int) ((total + safeSize - 1) / safeSize);
        return new CvPage<>(summaries, safePage, safeSize, total, totalPages);
    }

    @Override
    public Optional<CvDocument> updateIfVersionMatches(CvDocument document, int expectedVersion) {
        if (document == null || isBlank(document.ownerId()) || isBlank(document.id()) || !ObjectId.isValid(document.id())) {
            return Optional.empty();
        }
        Query query = Query.query(Criteria.where("_id").is(new ObjectId(document.id()))
                .and("ownerId").is(document.ownerId())
                .and("deletedAt").is(null)
                .and("version").is(expectedVersion));

        Instant effectiveUpdatedAt = document.updatedAt() != null ? document.updatedAt() : Instant.now();
        Update update = new Update()
                .set("title", document.title())
                .set("schemaVersion", document.schemaVersion())
                .set("content", toBsonDocument(document.content()))
                .set("updatedAt", effectiveUpdatedAt)
                .inc("version", 1);

        CvDocumentEntity updated = requireMongoTemplate().findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                CvDocumentEntity.class
        );
        return Optional.ofNullable(updated).map(this::toDomain);
    }

    @Override
    public boolean softDeleteIfVersionMatches(String ownerId, String id, int expectedVersion, Instant deletedAt) {
        if (isBlank(ownerId) || isBlank(id) || !ObjectId.isValid(id)) {
            return false;
        }
        Instant effectiveDeletedAt = deletedAt != null ? deletedAt : Instant.now();
        Query query = Query.query(Criteria.where("_id").is(new ObjectId(id))
                .and("ownerId").is(ownerId)
                .and("deletedAt").is(null)
                .and("version").is(expectedVersion));
        Update update = new Update()
                .set("deletedAt", effectiveDeletedAt)
                .set("updatedAt", effectiveDeletedAt)
                .inc("version", 1);

        UpdateResult result = requireMongoTemplate().updateFirst(query, update, CvDocumentEntity.class);
        return result != null && result.getModifiedCount() > 0;
    }

    private MongoTemplate requireMongoTemplate() {
        if (mongoTemplate == null) {
            throw new CvServiceUnavailableException("MongoDB persistence is unavailable");
        }
        return mongoTemplate;
    }

    private CvDocumentEntity toEntity(CvDocument domain) {
        CvDocumentEntity entity = new CvDocumentEntity();
        entity.setId(resolveObjectIdHex(domain.id()));
        entity.setOwnerId(domain.ownerId());
        entity.setTitle(domain.title());
        entity.setSchemaVersion(domain.schemaVersion());
        entity.setVersion(domain.version());
        entity.setContent(toBsonDocument(domain.content()));
        entity.setCreation(toCreationDocument(domain.creationInfo()));
        entity.setCreatedAt(domain.createdAt());
        entity.setUpdatedAt(domain.updatedAt());
        entity.setDeletedAt(domain.deletedAt());
        return entity;
    }

    private CvDocument toDomain(CvDocumentEntity entity) {
        Document content = entity.getContent();
        String templateId = extractContentAttr(content, "templateId");
        String locale = extractContentAttr(content, "locale");
        List<String> referencedAssetIds = extractReferencedAssetIds(content);
        Instant deletedAt = entity.getDeletedAt();
        return new CvDocument(
                entity.getId(),
                entity.getOwnerId(),
                entity.getTitle(),
                templateId,
                locale,
                entity.getSchemaVersion(),
                entity.getVersion(),
                content,
                referencedAssetIds,
                toDomainCreationInfo(entity.getCreation()),
                deletedAt != null,
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                deletedAt
        );
    }

    private CvDocumentSummary toSummary(CvDocumentEntity entity) {
        Document content = entity.getContent();
        return new CvDocumentSummary(
                entity.getId(),
                entity.getOwnerId(),
                entity.getTitle(),
                extractContentAttr(content, "templateId"),
                extractContentAttr(content, "locale"),
                entity.getSchemaVersion(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private static CreationDocument toCreationDocument(CvCreationInfo info) {
        if (info == null) {
            return null;
        }
        CreationDocument creation = new CreationDocument();
        creation.setClientRequestId(info.clientRequestId());
        creation.setRequestHash(info.requestHash());
        creation.setOperation(toPersistedOperation(info.operationType()));
        if (!isBlank(info.sourceDocumentId()) && ObjectId.isValid(info.sourceDocumentId())) {
            creation.setSourceDocumentId(new ObjectId(info.sourceDocumentId()));
        }
        creation.setSourceVersion(info.sourceVersion());
        return creation;
    }

    private static CvCreationInfo toDomainCreationInfo(CreationDocument creation) {
        if (creation == null) {
            return null;
        }
        String sourceDocId = creation.getSourceDocumentId() != null
                ? creation.getSourceDocumentId().toHexString()
                : null;
        return new CvCreationInfo(
                toDomainOperation(creation.getOperation()),
                sourceDocId,
                creation.getSourceVersion(),
                creation.getClientRequestId(),
                creation.getRequestHash()
        );
    }

    private static String toPersistedOperation(CvOperationType operationType) {
        if (operationType == null) {
            return null;
        }
        return switch (operationType) {
            case CREATE_TEMPLATE -> OP_CREATE_TEMPLATE;
            case CREATE_CONTENT -> OP_CREATE_CONTENT;
            case DUPLICATE -> OP_DUPLICATE;
        };
    }

    private static CvOperationType toDomainOperation(String operation) {
        if (isBlank(operation)) {
            return null;
        }
        return switch (operation.strip().toLowerCase(Locale.ROOT)) {
            case OP_CREATE_TEMPLATE, "create_template" -> CvOperationType.CREATE_TEMPLATE;
            case OP_CREATE_CONTENT, "create_content" -> CvOperationType.CREATE_CONTENT;
            case OP_DUPLICATE -> CvOperationType.DUPLICATE;
            default -> CvOperationType.valueOf(operation.strip().toUpperCase(Locale.ROOT));
        };
    }

    private static Document toBsonDocument(Map<?, ?> source) {
        Document doc = new Document();
        if (source == null) {
            return doc;
        }
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            String key = String.valueOf(entry.getKey());
            if ("_class".equals(key)) {
                continue;
            }
            doc.put(key, toBsonValue(entry.getValue()));
        }
        return doc;
    }

    private static Object toBsonValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            return toBsonDocument(map);
        }
        if (value instanceof List<?> list) {
            List<Object> converted = new ArrayList<>(list.size());
            for (Object item : list) {
                converted.add(toBsonValue(item));
            }
            return converted;
        }
        return value;
    }

    private static String extractContentAttr(Map<?, ?> content, String key) {
        if (content == null) {
            return null;
        }
        Object attrsObj = content.get("attrs");
        if (!(attrsObj instanceof Map<?, ?> attrs)) {
            return null;
        }
        Object val = attrs.get(key);
        return val instanceof String s && !s.isBlank() ? s : null;
    }

    private static List<String> extractReferencedAssetIds(Map<?, ?> content) {
        if (content == null || content.isEmpty()) {
            return List.of();
        }
        Set<String> assetIds = new LinkedHashSet<>();
        collectAvatarAssetIds(content, assetIds);
        return List.copyOf(assetIds);
    }

    private static void collectAvatarAssetIds(Object nodeObj, Set<String> assetIds) {
        if (!(nodeObj instanceof Map<?, ?> node)) {
            return;
        }
        if ("cvAvatar".equals(node.get("type")) && node.get("attrs") instanceof Map<?, ?> attrs) {
            addNonBlankString(attrs.get("assetId"), assetIds);
            addNonBlankString(attrs.get("avatarAssetId"), assetIds);
        }
        if (node.get("content") instanceof List<?> children) {
            for (Object child : children) {
                collectAvatarAssetIds(child, assetIds);
            }
        }
    }

    private static void addNonBlankString(Object value, Set<String> target) {
        if (value instanceof String s && !s.isBlank()) {
            target.add(s.strip());
        }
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
