package com.searchjob.profile.adapter.out.persistence.document;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;
import org.springframework.data.mongodb.core.mapping.MongoId;

import java.time.Instant;

/**
 * MongoDB entity mapped to the {@code cv_documents} collection.
 */
@org.springframework.data.mongodb.core.mapping.Document("cv_documents")
public class CvDocumentEntity {

    @Id
    @MongoId(FieldType.OBJECT_ID)
    private String id;

    private String ownerId;
    private String title;
    private int schemaVersion;
    private int version;

    /**
     * Native BSON Document storing the Tiptap CV content tree without {@code _class} metadata.
     */
    private Document content;

    private CreationDocument creation;

    private Instant createdAt;
    private Instant updatedAt;
    private Instant deletedAt;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(String ownerId) {
        this.ownerId = ownerId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(int schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public Document getContent() {
        return content;
    }

    public void setContent(Document content) {
        this.content = content;
    }

    public CreationDocument getCreation() {
        return creation;
    }

    public void setCreation(CreationDocument creation) {
        this.creation = creation;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    /**
     * Nested creation lineage and idempotency metadata stored inside {@code cv_documents.creation}.
     */
    public static class CreationDocument {

        private String clientRequestId;
        private String requestHash;
        private String operation;

        @Field("sourceDocumentId")
        private ObjectId sourceDocumentId;

        private Integer sourceVersion;

        public String getClientRequestId() {
            return clientRequestId;
        }

        public void setClientRequestId(String clientRequestId) {
            this.clientRequestId = clientRequestId;
        }

        public String getRequestHash() {
            return requestHash;
        }

        public void setRequestHash(String requestHash) {
            this.requestHash = requestHash;
        }

        public String getOperation() {
            return operation;
        }

        public void setOperation(String operation) {
            this.operation = operation;
        }

        public ObjectId getSourceDocumentId() {
            return sourceDocumentId;
        }

        public void setSourceDocumentId(ObjectId sourceDocumentId) {
            this.sourceDocumentId = sourceDocumentId;
        }

        public Integer getSourceVersion() {
            return sourceVersion;
        }

        public void setSourceVersion(Integer sourceVersion) {
            this.sourceVersion = sourceVersion;
        }
    }
}
