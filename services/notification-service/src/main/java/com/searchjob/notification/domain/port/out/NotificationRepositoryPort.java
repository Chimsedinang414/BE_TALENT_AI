package com.searchjob.notification.domain.port.out;

import com.searchjob.notification.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.Instant;

import java.util.List;
import java.util.Optional;

/**
 * Outbound port: notification persistence.
 */
public interface NotificationRepositoryPort {

    Notification insert(Notification notification);

    Notification save(Notification notification);

    Optional<Notification> findByIdAndRecipientId(String id, String recipientId);

    Page<Notification> findAllByRecipientId(String recipientId, Pageable pageable);

    Page<Notification> findAllByRecipientIdAndReadFalse(String recipientId, Pageable pageable);

    Page<Notification> findAfterId(String recipientId, Boolean unreadOnly, Instant createdAt, String id, Pageable pageable);

    List<Notification> findAllUnread(String recipientId);

    List<Notification> saveAll(List<Notification> notifications);

    long countByRecipientIdAndReadFalse(String recipientId);
}
