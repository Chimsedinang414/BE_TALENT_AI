package com.searchjob.chat.adapter.out.persistence;

import com.searchjob.chat.adapter.out.persistence.document.ChatBlockDocument;
import com.searchjob.chat.domain.port.out.ChatBlockRepositoryPort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * MongoDB adapter for {@link ChatBlockRepositoryPort}.
 */
@Repository
public class ChatBlockMongoAdapter implements ChatBlockRepositoryPort {

    private final MongoTemplate mongo;

    public ChatBlockMongoAdapter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void block(String candidateId, String companyId, String recruiterId, Instant now) {
        String id = ChatBlockRepositoryPort.pairKey(candidateId, companyId);
        Query query = Query.query(Criteria.where("_id").is(id));
        Update upsert = new Update()
                .setOnInsert("candidateId", candidateId)
                .setOnInsert("companyId", companyId)
                .setOnInsert("recruiterId", recruiterId)
                .setOnInsert("createdAt", now);
        mongo.upsert(query, upsert, ChatBlockDocument.class);
    }

    @Override
    public void unblock(String candidateId, String companyId) {
        String id = ChatBlockRepositoryPort.pairKey(candidateId, companyId);
        mongo.remove(Query.query(Criteria.where("_id").is(id)), ChatBlockDocument.class);
    }

    @Override
    public boolean isBlocked(String candidateId, String companyId) {
        String id = ChatBlockRepositoryPort.pairKey(candidateId, companyId);
        return mongo.exists(Query.query(Criteria.where("_id").is(id)), ChatBlockDocument.class);
    }

    @Override
    public Set<String> findBlockedPairs(String userId, Collection<String> partnerIds) {
        if (partnerIds == null || partnerIds.isEmpty()) {
            return Set.of();
        }
        ListBuilder ids = new ListBuilder(userId, partnerIds);
        Query query = Query.query(Criteria.where("_id").in(ids.possibleKeys()));
        query.fields().include("_id");
        return mongo.find(query, ChatBlockDocument.class).stream()
                .map(doc -> doc.id)
                .collect(Collectors.toUnmodifiableSet());
    }

    private record ListBuilder(String userId, Collection<String> partnerIds) {
        Set<String> possibleKeys() {
            return partnerIds.stream()
                    .flatMap(partner -> java.util.stream.Stream.of(
                            ChatBlockRepositoryPort.pairKey(userId, partner),
                            ChatBlockRepositoryPort.pairKey(partner, userId)))
                    .collect(Collectors.toUnmodifiableSet());
        }
    }
}
