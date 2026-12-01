package com.searchjob.notification.repository;

import com.searchjob.notification.entity.NotificationPreferences;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface NotificationPreferencesRepository extends MongoRepository<NotificationPreferences, String> {
}
