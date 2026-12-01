package com.searchjob.notification.repository;

import com.searchjob.notification.entity.PushDelivery;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;

public interface PushDeliveryRepository extends MongoRepository<PushDelivery, String> {
    long countByStatus(String status);
    List<PushDelivery> findByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
            String status, Instant now, Pageable pageable);
}
