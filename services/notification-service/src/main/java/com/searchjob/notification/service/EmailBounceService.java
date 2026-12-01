package com.searchjob.notification.service;

import com.searchjob.notification.entity.EmailSuppression;
import com.searchjob.notification.repository.EmailSuppressionRepository;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.regex.Pattern;

@Service
public class EmailBounceService {
    private final EmailSuppressionRepository suppressions;
    private final MongoTemplate mongo;

    public EmailBounceService(EmailSuppressionRepository suppressions, MongoTemplate mongo) {
        this.suppressions = suppressions;
        this.mongo = mongo;
    }

    public boolean isSuppressed(String email) {
        return email != null && suppressions.existsById(normalize(email));
    }

    public void recordBounce(String email, String eventId, String reason) {
        String normalized = normalize(email);
        EmailSuppression suppression = suppressions.findById(normalized).orElseGet(EmailSuppression::new);
        suppression.id = normalized;
        suppression.email = normalized;
        suppression.providerEventId = eventId;
        suppression.reason = truncate(reason);
        suppression.createdAt = suppression.createdAt == null ? Instant.now() : suppression.createdAt;
        suppression.updatedAt = Instant.now();
        suppressions.save(suppression);

        Query pending = new Query(Criteria.where("recipientEmail").regex("^" + Pattern.quote(normalized) + "$", "i")
                .and("status").is("PENDING"));
        mongo.updateMulti(pending, new Update().set("status", "FAILED_PERMANENT")
                .set("lastError", "Email address bounced").set("updatedAt", Instant.now()), "email_deliveries");
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static String truncate(String value) {
        if (value == null) return "Bounced";
        return value.length() > 300 ? value.substring(0, 300) : value;
    }
}
