package com.searchjob.profile.config;

import com.searchjob.profile.adapter.out.persistence.document.CvDocumentEntity;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;

/**
 * Ensures required MongoDB indexes exist for {@code cv_documents} on application startup.
 */
@Configuration
public class CvMongoIndexConfig implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CvMongoIndexConfig.class);

    public static final String INDEX_OWNER_ACTIVE_UPDATED = "cv_owner_active_updated";
    public static final String INDEX_OWNER_CREATION_REQUEST_UNIQUE = "cv_owner_creation_request_unique";

    private final ObjectProvider<MongoTemplate> mongoTemplateProvider;

    public CvMongoIndexConfig(ObjectProvider<MongoTemplate> mongoTemplateProvider) {
        this.mongoTemplateProvider = mongoTemplateProvider;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureIndexes();
    }

    public void ensureIndexes() {
        MongoTemplate mongoTemplate = mongoTemplateProvider.getIfAvailable();
        if (mongoTemplate == null) {
            log.debug("[CvMongoIndexConfig] Skipping CV Mongo index initialization because MongoTemplate is unavailable");
            return;
        }
        try {
            IndexOperations indexOps = mongoTemplate.indexOps(CvDocumentEntity.class);

            Index activeUpdatedIndex = new Index()
                    .named(INDEX_OWNER_ACTIVE_UPDATED)
                    .on("ownerId", Sort.Direction.ASC)
                    .on("deletedAt", Sort.Direction.ASC)
                    .on("updatedAt", Sort.Direction.DESC)
                    .on("_id", Sort.Direction.DESC);
            indexOps.createIndex(activeUpdatedIndex);

            Index creationRequestUniqueIndex = new Index()
                    .named(INDEX_OWNER_CREATION_REQUEST_UNIQUE)
                    .on("ownerId", Sort.Direction.ASC)
                    .on("creation.clientRequestId", Sort.Direction.ASC)
                    .unique()
                    .partial(PartialIndexFilter.of(
                            new Document("creation.clientRequestId", new Document("$type", "string"))));
            indexOps.createIndex(creationRequestUniqueIndex);
        } catch (RuntimeException ex) {
            log.warn("[CvMongoIndexConfig] Could not ensure CV MongoDB indexes: {}", ex.getMessage());
        }
    }
}
