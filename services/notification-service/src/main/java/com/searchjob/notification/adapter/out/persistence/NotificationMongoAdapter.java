package com.searchjob.notification.adapter.out.persistence;

import com.searchjob.notification.domain.port.out.NotificationRepositoryPort;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.repository.NotificationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

/**
 * Outbound adapter: persists notifications in MongoDB.
 */
public class NotificationMongoAdapter implements NotificationRepositoryPort {

    private final NotificationRepository repository;

    public NotificationMongoAdapter(NotificationRepository repository) {
        this.repository = repository;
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
