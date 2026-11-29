package com.searchjob.notification.domain.port.out;

import com.searchjob.notification.entity.EmailDelivery;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Outbound port: email delivery job persistence.
 */
public interface EmailDeliveryRepositoryPort {

    EmailDelivery insert(EmailDelivery delivery);

    EmailDelivery save(EmailDelivery delivery);

    Optional<EmailDelivery> findById(String id);

    List<EmailDelivery> findByStatusAndNextRetryAtLessThanEqual(String status, Instant now, Pageable pageable);

    EmailDelivery claimForSending(String deliveryId);
}
