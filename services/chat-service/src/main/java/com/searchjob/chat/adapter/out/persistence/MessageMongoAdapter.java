package com.searchjob.chat.adapter.out.persistence;

import com.searchjob.chat.adapter.out.persistence.document.MessageDocument;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.CursorPage;
import com.searchjob.chat.domain.model.MessageType;
import com.searchjob.chat.domain.port.out.MessageRepositoryPort;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * MongoDB adapter for {@link MessageRepositoryPort} leveraging UUIDv7 ordering for zero-sort-overhead cursor pagination.
 */
@Repository
public class MessageMongoAdapter implements MessageRepositoryPort {

    private final MongoTemplate mongo;

    public MessageMongoAdapter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public PersistMessageResult saveIdempotent(ChatMessage message) {
        try {
            MessageDocument inserted = mongo.insert(ChatPersistenceMapper.toDocument(message));
            return new PersistMessageResult(ChatPersistenceMapper.toDomain(inserted), true);
        } catch (DuplicateKeyException duplicate) {
            Query lookup = Query.query(Criteria.where("convId").is(message.conversationId())
                    .and("senderId").is(message.senderId())
                    .and("clientMsgId").is(message.clientMessageId()))
                    .limit(1);
            MessageDocument existing = mongo.findOne(lookup, MessageDocument.class);
            if (existing == null) {
                throw duplicate;
            }
            return new PersistMessageResult(ChatPersistenceMapper.toDomain(existing), false);
        }
    }

    @Override
    public Optional<ChatMessage> findByIdAndConversationId(String messageId, String conversationId) {
        Query query = Query.query(Criteria.where("_id").is(messageId).and("convId").is(conversationId)).limit(1);
        return Optional.ofNullable(mongo.findOne(query, MessageDocument.class))
                .map(ChatPersistenceMapper::toDomain);
    }

    @Override
    public Optional<ChatMessage> updateContent(
            String conversationId,
            String messageId,
            String senderId,
            String newContent,
            Instant editedAt) {
        Query query = Query.query(Criteria.where("_id").is(messageId)
                .and("convId").is(conversationId)
                .and("senderId").is(senderId)
                .and("type").is(MessageType.TEXT.wireValue())
                .and("deletedAt").is(null));
        Update update = new Update()
                .set("content", newContent)
                .set("editedAt", editedAt);
        MessageDocument updated = mongo.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                MessageDocument.class);
        return Optional.ofNullable(updated).map(ChatPersistenceMapper::toDomain);
    }

    @Override
    public Optional<ChatMessage> markDeleted(
            String conversationId,
            String messageId,
            String senderId,
            Instant deletedAt) {
        Query query = Query.query(Criteria.where("_id").is(messageId)
                .and("convId").is(conversationId)
                .and("senderId").is(senderId)
                .and("type").is(MessageType.TEXT.wireValue())
                .and("deletedAt").is(null));
        Update update = new Update()
                .set("content", "")
                .set("deletedAt", deletedAt)
                .unset("editedAt");
        MessageDocument updated = mongo.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                MessageDocument.class);
        return Optional.ofNullable(updated).map(ChatPersistenceMapper::toDomain);
    }

    @Override
    public CursorPage<ChatMessage> findBefore(String conversationId, String beforeMessageId, int limit) {
        Criteria criteria = Criteria.where("convId").is(conversationId);
        if (beforeMessageId != null && !beforeMessageId.isBlank()) {
            criteria = criteria.and("_id").lt(beforeMessageId);
        }
        Query query = Query.query(criteria)
                .with(Sort.by(Sort.Order.desc("_id")))
                .limit(limit + 1);

        List<MessageDocument> docs = mongo.find(query, MessageDocument.class);
        boolean hasMore = docs.size() > limit;
        List<MessageDocument> slice = hasMore ? docs.subList(0, limit) : docs;
        List<ChatMessage> items = slice.stream().map(ChatPersistenceMapper::toDomain).toList();
        String nextCursor = hasMore ? slice.getLast().id : null;
        return new CursorPage<>(items, nextCursor, hasMore);
    }

    @Override
    public CursorPage<ChatMessage> findAfter(String conversationId, String afterMessageId, int limit) {
        Criteria criteria = Criteria.where("convId").is(conversationId).and("_id").gt(afterMessageId);
        Query query = Query.query(criteria)
                .with(Sort.by(Sort.Order.asc("_id")))
                .limit(limit + 1);

        List<MessageDocument> docs = mongo.find(query, MessageDocument.class);
        boolean hasMore = docs.size() > limit;
        List<MessageDocument> slice = hasMore ? docs.subList(0, limit) : docs;
        List<ChatMessage> items = slice.stream().map(ChatPersistenceMapper::toDomain).toList();
        String nextCursor = hasMore ? slice.getLast().id : null;
        return new CursorPage<>(items, nextCursor, hasMore);
    }

    @Override
    public void shortenExpirationByConversationId(String conversationId, Instant newExpireAt) {
        Query query = Query.query(Criteria.where("convId").is(conversationId).and("expireAt").gt(newExpireAt));
        mongo.updateMulti(query, new Update().set("expireAt", newExpireAt), MessageDocument.class);
    }
}
