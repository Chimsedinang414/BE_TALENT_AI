package com.searchjob.notification.repository;

import com.searchjob.notification.entity.NotificationDevice;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface NotificationDeviceRepository extends MongoRepository<NotificationDevice, String> {
    List<NotificationDevice> findAllByRecipientId(String recipientId);
    Optional<NotificationDevice> findByIdAndRecipientId(String id, String recipientId);
    void deleteAllByRecipientId(String recipientId);
}
