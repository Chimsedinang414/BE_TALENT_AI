package com.searchjob.notification.adapter.out.persistence;

import com.searchjob.notification.domain.port.out.NotificationRepositoryPort;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.repository.NotificationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;
import java.util.Optional;

/**
 * Outbound adapter: persists notifications in MongoDB.
 */
public class NotificationMongoAdapter implements NotificationRepositoryPort {

    private final NotificationRepository repository;
    private final MongoTemplate mongoTemplate;

    public NotificationMongoAdapter(NotificationRepository repository, MongoTemplate mongoTemplate) {
        this.repository = repository;
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public Notification insert(Notification notification) {
        return repository.insert(notification);
    }

    @Override
    public Notification save(Notification notification) {
        return repository.save(notification);
    }

    @Override
    public Optional<Notification> findByIdAndRecipientId(String id, String recipientId) {
        return repository.findByIdAndRecipientId(id, recipientId);
    }

    @Override
    public Page<Notification> findAllByRecipientId(String recipientId, Pageable pageable) {
        return repository.findAllByRecipientIdOrderByCreatedAtDesc(recipientId, pageable);
    }

    @Override
    public Page<Notification> findAllByRecipientIdAndReadFalse(String recipientId, Pageable pageable) {
        return repository.findAllByRecipientIdAndReadOrderByCreatedAtDesc(recipientId, false, pageable);
    }

    @Override
    public Page<Notification> findAfterId(String recipientId, Boolean unreadOnly, java.time.Instant createdAt,
                                          String id, Pageable pageable) {
        Criteria cursor = new Criteria().orOperator(
                Criteria.where("createdAt").gt(createdAt),
                new Criteria().andOperator(Criteria.where("createdAt").is(createdAt), Criteria.where("id").gt(id)));
        Criteria criteria = Boolean.TRUE.equals(unreadOnly)
                ? new Criteria().andOperator(Criteria.where("recipientId").is(recipientId),
                    Criteria.where("read").is(false), cursor)
                : new Criteria().andOperator(Criteria.where("recipientId").is(recipientId), cursor);
        Query query = new Query(criteria).with(Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id")))
                .with(pageable);
        Query countQuery = new Query(criteria);
        return new PageImpl<>(mongoTemplate.find(query, Notification.class), pageable,
                mongoTemplate.count(countQuery, Notification.class));
    }

    @Override
    public List<Notification> findAllUnread(String recipientId) {
        return repository.findAllByRecipientIdAndReadFalse(recipientId);
    }

    @Override
    public List<Notification> saveAll(List<Notification> notifications) {
        return repository.saveAll(notifications);
    }

    @Override
    public long countByRecipientIdAndReadFalse(String recipientId) {
        return repository.countByRecipientIdAndReadFalse(recipientId);
    }
}
