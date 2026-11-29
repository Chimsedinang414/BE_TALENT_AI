package com.searchjob.notification.adapter.out.persistence;

import com.searchjob.notification.domain.port.out.EmailDeliveryRepositoryPort;
import com.searchjob.notification.entity.EmailDelivery;
import com.searchjob.notification.repository.EmailDeliveryRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Outbound adapter: persists email delivery tasks in MongoDB.
 */
public class EmailDeliveryMongoAdapter implements EmailDeliveryRepositoryPort {

    private final EmailDeliveryRepository repository;
    private final MongoTemplate mongoTemplate;

    public EmailDeliveryMongoAdapter(EmailDeliveryRepository repository, MongoTemplate mongoTemplate) {
        this.repository = repository;
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public EmailDelivery insert(EmailDelivery delivery) {
        return repository.insert(delivery);
    }

    @Override
    public EmailDelivery save(EmailDelivery delivery) {
        return repository.save(delivery);
    }

    @Override
    public Optional<EmailDelivery> findById(String id) {
        return repository.findById(id);
    }

    @Override
    public List<EmailDelivery> findByStatusAndNextRetryAtLessThanEqual(String status, Instant now, Pageable pageable) {
        return repository.findByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(status, now, pageable);
    }

    @Override
    public EmailDelivery claimForSending(String deliveryId) {
        if (mongoTemplate == null) {
            return repository.findById(deliveryId).orElse(null);
        }
        Query query = new Query(Criteria.where("_id").is(deliveryId)
                .and("status").is(EmailDelivery.STATUS_PENDING));
        Update update = new Update()
                .set("status", EmailDelivery.STATUS_SENDING)
                .set("updatedAt", Instant.now());
        return mongoTemplate.findAndModify(
                query, update, FindAndModifyOptions.options().returnNew(true), EmailDelivery.class);
    }
}
