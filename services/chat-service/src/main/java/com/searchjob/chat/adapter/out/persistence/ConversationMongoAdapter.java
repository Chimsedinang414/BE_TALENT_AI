package com.searchjob.chat.adapter.out.persistence;

import com.searchjob.chat.adapter.out.persistence.document.ConversationDocument;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.Conversation;
import com.searchjob.chat.domain.model.LastMessagePreview;
import org.springframework.data.mongodb.core.query.Update;
import com.searchjob.chat.domain.model.CursorPage;
import com.searchjob.chat.domain.model.UnreadSummary;
import com.searchjob.chat.domain.port.out.ConversationRepositoryPort;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * MongoDB adapter for {@link ConversationRepositoryPort} using cursor pagination and projection-light unread queries.
 */
@Repository
public class ConversationMongoAdapter implements ConversationRepositoryPort {

    private final MongoTemplate mongo;

    public ConversationMongoAdapter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public Conversation save(Conversation conversation) {
        ConversationDocument saved = mongo.save(ChatPersistenceMapper.toDocument(conversation));
        return ChatPersistenceMapper.toDomain(saved);
    }

    @Override
    public boolean recordInterviewMessage(ChatMessage message, boolean candidateResponse) {
        // A Kafka retry can finish a failed inbox update without double-counting a delivered message.
        Criteria newer = new Criteria().orOperator(Criteria.where("lastMsg.id").exists(false),
                Criteria.where("lastMsg.id").lt(message.id()));
        Query query = Query.query(Criteria.where("_id").is(message.conversationId())
                .and("status").ne("CLOSED").andOperator(newer));
        var last = new ConversationDocument.LastMsgSubDocument();
        last.id = message.id();
        last.senderId = message.senderId();
        last.preview = LastMessagePreview.fromMessage(message).preview();
        last.at = message.createdAt();
        Update update = new Update().set("lastMsg", last).set("updatedAt", message.createdAt())
                .set("expireAt", message.expireAt())
                .inc(candidateResponse ? "recruiterUnread" : "candidateUnread", 1);
        return mongo.updateFirst(query, update, ConversationDocument.class).getModifiedCount() == 1;
    }

    @Override
    public boolean updateLastMessagePreviewIfMatch(String conversationId, String messageId, String newPreview) {
        Query query = Query.query(Criteria.where("_id").is(conversationId).and("lastMsg.id").is(messageId));
        Update update = new Update().set("lastMsg.preview", newPreview);
        return mongo.updateFirst(query, update, ConversationDocument.class).getModifiedCount() == 1;
    }

    @Override
    public Optional<Conversation> findById(String conversationId) {
        ConversationDocument doc = mongo.findById(conversationId, ConversationDocument.class);
        return Optional.ofNullable(doc).map(ChatPersistenceMapper::toDomain);
    }

    @Override
    public Optional<Conversation> findByPair(String companyId, String candidateId) {
        Query query = Query.query(Criteria.where("companyId").is(companyId).and("candidateId").is(candidateId));
        return Optional.ofNullable(mongo.findOne(query, ConversationDocument.class)).map(ChatPersistenceMapper::toDomain);
    }

    @Override
    public Optional<Conversation> findByApplicationId(String applicationId) {
        Query query = Query.query(new Criteria().orOperator(Criteria.where("appId").is(applicationId),
                Criteria.where("contexts.applicationId").is(applicationId))).limit(1);
        return Optional.ofNullable(mongo.findOne(query, ConversationDocument.class))
                .map(ChatPersistenceMapper::toDomain);
    }

    @Override
    public CursorPage<Conversation> findInboxByUser(String userId, String companyId, String cursor, int limit) {
        Criteria participantCriteria = companyId == null
                ? Criteria.where("candidateId").is(userId) : Criteria.where("companyId").is(companyId);

        Criteria finalCriteria = applyCursor(participantCriteria, cursor);
        Query query = Query.query(finalCriteria)
                .with(Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("_id")))
                .limit(limit + 1);

        List<ConversationDocument> docs = mongo.find(query, ConversationDocument.class);
        boolean hasMore = docs.size() > limit;
        List<ConversationDocument> slice = hasMore ? docs.subList(0, limit) : docs;

        List<Conversation> items = slice.stream().map(ChatPersistenceMapper::toDomain).toList();
        String nextCursor = hasMore
                ? encodeCursor(slice.getLast().updatedAt, slice.getLast().id)
                : null;
        return new CursorPage<>(items, nextCursor, hasMore);
    }

    @Override
    public UnreadSummary countUnreadByUser(String userId, String companyId) {
        Criteria hasUnreadCriteria = companyId == null
                ? Criteria.where("candidateId").is(userId).and("candidateUnread").gt(0)
                : Criteria.where("companyId").is(companyId).and("recruiterUnread").gt(0);

        Query query = Query.query(hasUnreadCriteria);
        query.fields()
                .include("candidateId")
                .include("recruiterId")
                .include("candidateUnread")
                .include("recruiterUnread");

        List<ConversationDocument> unreadDocs = mongo.find(query, ConversationDocument.class);
        int totalMessages = 0;
        for (ConversationDocument doc : unreadDocs) {
            totalMessages += companyId != null ? doc.recruiterUnread : doc.candidateUnread;
        }
        return new UnreadSummary(unreadDocs.size(), totalMessages);
    }

    private static Criteria applyCursor(Criteria participantCriteria, String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return participantCriteria;
        }
        DecodedCursor decoded = decodeCursor(cursor);
        Criteria cursorCriteria = new Criteria().orOperator(
                Criteria.where("updatedAt").lt(decoded.updatedAt()),
                Criteria.where("updatedAt").is(decoded.updatedAt()).and("_id").lt(decoded.id()));
        return new Criteria().andOperator(participantCriteria, cursorCriteria);
    }

    static String encodeCursor(Instant updatedAt, String id) {
        String raw = updatedAt.toEpochMilli() + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static DecodedCursor decodeCursor(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor.trim()), StandardCharsets.UTF_8);
            int sep = raw.indexOf('|');
            if (sep <= 0 || sep == raw.length() - 1) {
                throw new IllegalArgumentException("Malformed cursor");
            }
            long millis = Long.parseLong(raw.substring(0, sep));
            String id = raw.substring(sep + 1);
            return new DecodedCursor(Instant.ofEpochMilli(millis), id);
        } catch (RuntimeException ex) {
            throw new ChatDomainException(ChatErrorCode.VALIDATION_FAILED, "Giá trị cursor phân trang không hợp lệ", ex);
        }
    }

    private record DecodedCursor(Instant updatedAt, String id) {}
}
