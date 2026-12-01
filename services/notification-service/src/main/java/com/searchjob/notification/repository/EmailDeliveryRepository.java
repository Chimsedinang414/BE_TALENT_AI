package com.searchjob.notification.repository;

import com.searchjob.notification.entity.EmailDelivery;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface EmailDeliveryRepository extends MongoRepository<EmailDelivery, String> {

    long countByStatus(String status);

    List<EmailDelivery> findByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
            String status, Instant now, Pageable pageable);
}
