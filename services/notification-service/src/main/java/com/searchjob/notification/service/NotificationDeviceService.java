package com.searchjob.notification.service;

import com.searchjob.notification.dto.RegisterDeviceRequest;
import com.searchjob.notification.entity.NotificationDevice;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class NotificationDeviceService {
    private final MongoTemplate mongo;
    private boolean indexed;

    public NotificationDeviceService(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    // Lazy so deployments without mobile clients do not need new indexes at startup.
    private synchronized void ensureIndexes() {
        if (indexed) return;
        var indexes = mongo.indexOps(NotificationDevice.class);
        indexes.createIndex(new Index("token", Sort.Direction.ASC).unique().named("device_token_unique"));
        indexes.createIndex(new Index("installationId", Sort.Direction.ASC).unique().sparse()
                .named("device_installation_unique"));
        indexed = true;
    }

    public NotificationDevice register(String userId, RegisterDeviceRequest request) {
        String token = request.token().strip();
        if (token.isEmpty() || !"android".equalsIgnoreCase(request.platform()) || token.startsWith("ExpoPushToken[")
                || token.startsWith("ExponentPushToken[") || token.chars().anyMatch(Character::isWhitespace)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected an Android FCM token");
        }
        ensureIndexes();
        String installation = request.installationId() == null ? null : request.installationId().toLowerCase(Locale.ROOT);
        Criteria identity = Criteria.where("token").is(token);
        if (installation != null) {
            // Upgrade a token-only registration in place, but never take over another installation.
            identity = new Criteria().orOperator(Criteria.where("installationId").is(installation),
                    Criteria.where("token").is(token).and("installationId").is(null));
        }
        Query query = new Query(Criteria.where("recipientId").is(userId)).addCriteria(identity);
        Instant now = Instant.now();
        Update update = new Update().set("token", token).set("updatedAt", now)
                .setOnInsert("id", UUID.randomUUID().toString()).setOnInsert("createdAt", now)
                .setOnInsert("platform", "android").setOnInsert("recipientId", userId);
        if (installation != null) update.set("installationId", installation);

        try {
            return mongo.findAndModify(query, update, FindAndModifyOptions.options().upsert(true).returnNew(true),
                    NotificationDevice.class);
        } catch (DuplicateKeyException conflict) {
            // A concurrent identical registration can win the insert. Never retry a conflicting token swap.
            Criteria same = Criteria.where("recipientId").is(userId).and("token").is(token);
            if (installation != null) same.and("installationId").is(installation);
            var existing = mongo.findOne(new Query(same), NotificationDevice.class);
            if (existing != null) return existing;
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Device or token already registered");
        }
    }

    public void unregister(String userId, String id) {
        var query = new Query(Criteria.where("id").is(id).and("recipientId").is(userId));
        if (mongo.remove(query, NotificationDevice.class).getDeletedCount() == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found");
        }
    }
}
