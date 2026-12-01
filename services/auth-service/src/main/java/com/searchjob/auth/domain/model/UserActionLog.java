package com.searchjob.auth.domain.model;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Immutable domain record of an administrative action performed on a user account. */
public class UserActionLog {

    private UUID id;
    private UUID userId;
    private UUID actorId;
    private String actorEmail;
    private String actorDisplayName;
    private UserActionType action;
    private String reason;
    private Map<String, Object> oldValue;
    private Map<String, Object> newValue;
    private Instant createdAt;

    public UserActionLog() {}

    public UserActionLog(
            UUID id,
            UUID userId,
            UUID actorId,
            String actorEmail,
            String actorDisplayName,
            UserActionType action,
            String reason,
            Map<String, Object> oldValue,
            Map<String, Object> newValue,
            Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.actorId = actorId;
        this.actorEmail = actorEmail;
        this.actorDisplayName = actorDisplayName;
        this.action = action;
        this.reason = reason;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.createdAt = createdAt;
    }

    public static UserActionLog create(
            UUID userId,
            User actor,
            UserActionType action,
            String reason,
            Map<String, Object> oldValue,
            Map<String, Object> newValue,
            Instant now) {
        return new UserActionLog(
                UUID.randomUUID(),
                userId,
                actor.getId(),
                actor.getEmail(),
                actor.getDisplayName(),
                action,
                reason,
                oldValue,
                newValue,
                now
        );
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public UUID getActorId() { return actorId; }
    public void setActorId(UUID actorId) { this.actorId = actorId; }
    public String getActorEmail() { return actorEmail; }
    public void setActorEmail(String actorEmail) { this.actorEmail = actorEmail; }
    public String getActorDisplayName() { return actorDisplayName; }
    public void setActorDisplayName(String actorDisplayName) { this.actorDisplayName = actorDisplayName; }
    public UserActionType getAction() { return action; }
    public void setAction(UserActionType action) { this.action = action; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Map<String, Object> getOldValue() { return oldValue; }
    public void setOldValue(Map<String, Object> oldValue) { this.oldValue = oldValue; }
    public Map<String, Object> getNewValue() { return newValue; }
    public void setNewValue(Map<String, Object> newValue) { this.newValue = newValue; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
