package com.searchjob.notification.repository;

import com.searchjob.notification.entity.EmailSuppression;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface EmailSuppressionRepository extends MongoRepository<EmailSuppression, String> {
}
