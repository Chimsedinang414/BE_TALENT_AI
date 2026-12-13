package com.searchjob.chat.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * Tracks active WebSocket sessions on this JVM, enforces per-user session caps,
 * refreshes lightweight Redis presence keys ({@code chat:p:{userId} -> instanceId}),
 * and evicts sessions whose JWT expires or is revoked.
 */
@Component
public class ChatWebSocketRegistry {

    public static final String PRESENCE_KEY_PREFIX = "chat:p:";
    private static final long MIN_TYPING_INTERVAL_MS = 2000L;

    private final ConcurrentHashMap<String, Set<String>> sessionsByUser = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, WebSocketSession> sockets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ScheduledFuture<?>> expiryTasks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, SessionIdentity> identities = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> lastTypingEpochMs = new ConcurrentHashMap<>();

    private final String instanceId;
    private final int maxSessionsPerUser;
    private final Duration presenceTtl;
    private final TaskScheduler scheduler;
    private final StringRedisTemplate redis;

    public ChatWebSocketRegistry(
            @Value("${chat.instance-id:chat-node-1}") String instanceId,
            @Value("${chat.websocket.max-sessions-per-user:6}") int maxSessionsPerUser,
            @Value("${chat.presence.ttl-seconds:60}") long presenceTtlSeconds,
            @Lazy TaskScheduler scheduler,
            StringRedisTemplate redis) {
        this.instanceId = instanceId;
        this.maxSessionsPerUser = Math.max(1, maxSessionsPerUser);
        this.presenceTtl = Duration.ofSeconds(Math.max(30, presenceTtlSeconds));
        this.scheduler = scheduler;
        this.redis = redis;
    }

    public String instanceId() {
        return instanceId;
    }

    public boolean hasLocalSession(String userId) {
        Set<String> sessions = sessionsByUser.get(userId);
        return sessions != null && !sessions.isEmpty();
    }

    public void trackSocket(WebSocketSession session) {
        sockets.put(session.getId(), session);
    }

    public void register(String userId, String sessionId, Instant expiresAt, String tokenId, Instant issuedAt) {
        if (userId == null || sessionId == null) {
            throw new IllegalArgumentException("Missing WebSocket session identity");
        }
        Set<String> sessions = sessionsByUser.computeIfAbsent(userId, ignored -> ConcurrentHashMap.newKeySet());
        synchronized (sessions) {
            if (sessions.size() >= maxSessionsPerUser) {
                throw new IllegalStateException("Maximum chat WebSocket sessions reached for user");
            }
            sessions.add(sessionId);
        }
        identities.put(sessionId, new SessionIdentity(userId, tokenId, issuedAt));
        writePresenceBestEffort(userId);

        if (expiresAt != null) {
            ScheduledFuture<?> task = scheduler.schedule(() -> closeSession(sessionId, "JWT expired"), expiresAt);
            if (task != null) {
                expiryTasks.put(sessionId, task);
            }
        }
    }

    public void unregister(String sessionId) {
        if (sessionId == null) {
            return;
        }
        sockets.remove(sessionId);
        lastTypingEpochMs.remove(sessionId);
        SessionIdentity removed = identities.remove(sessionId);
        ScheduledFuture<?> task = expiryTasks.remove(sessionId);
        if (task != null) {
            task.cancel(false);
        }
        if (removed != null) {
            removeUserSession(removed.userId(), sessionId);
            return;
        }
        sessionsByUser.forEach((userId, sessions) -> removeUserSession(userId, sessionId));
    }

    /**
     * In-memory per-session throttle (1 typing frame per 2s) so typing never hits Redis rate-limit keys.
     */
    public boolean allowTypingFrame(String sessionId) {
        if (sessionId == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        Long previous = lastTypingEpochMs.get(sessionId);
        if (previous != null && (now - previous) < MIN_TYPING_INTERVAL_MS) {
            return false;
        }
        lastTypingEpochMs.put(sessionId, now);
        return true;
    }

    @Scheduled(fixedDelayString = "${chat.presence.refresh-ms:25000}")
    public void refreshActivePresenceAndCheckRevocations() {
        sessionsByUser.forEach((userId, sessions) -> {
            if (!sessions.isEmpty()) {
                writePresenceBestEffort(userId);
            }
        });
        identities.forEach((sessionId, identity) -> {
            try {
                boolean revoked = identity.tokenId() != null
                        && Boolean.TRUE.equals(redis.hasKey("blacklist:token:" + identity.tokenId()));
                String revokedEpochRaw = redis.opsForValue().get("revoked:user:" + identity.userId());
                if (revokedEpochRaw != null && identity.issuedAt() != null) {
                    long revokedEpoch = Long.parseLong(revokedEpochRaw);
                    revoked |= identity.issuedAt().getEpochSecond() <= revokedEpoch;
                }
                revoked |= Boolean.TRUE.equals(redis.hasKey("blacklist:user:" + identity.userId()));
                if (revoked) {
                    closeSession(sessionId, "JWT revoked");
                }
            } catch (RuntimeException ignored) {
                // Keep active sockets alive through transient Redis blips; REST still enforces token checks.
            }
        });
    }

    private void removeUserSession(String userId, String sessionId) {
        Set<String> sessions = sessionsByUser.get(userId);
        if (sessions == null) {
            return;
        }
        boolean emptyAfterRemove;
        synchronized (sessions) {
            sessions.remove(sessionId);
            emptyAfterRemove = sessions.isEmpty();
            if (emptyAfterRemove) {
                sessionsByUser.remove(userId, sessions);
            }
        }
        if (emptyAfterRemove) {
            clearPresenceBestEffort(userId);
        }
    }

    private void writePresenceBestEffort(String userId) {
        try {
            redis.opsForValue().set(PRESENCE_KEY_PREFIX + userId, instanceId, presenceTtl);
        } catch (RuntimeException ignored) {
            // Presence is ephemeral; local socket delivery continues unaffected.
        }
    }

    private void clearPresenceBestEffort(String userId) {
        try {
            String key = PRESENCE_KEY_PREFIX + userId;
            String ownerNode = redis.opsForValue().get(key);
            if (instanceId.equals(ownerNode)) {
                redis.delete(key);
            }
        } catch (RuntimeException ignored) {
            // TTL will expire automatically within 60s.
        }
    }

    private void closeSession(String sessionId, String reason) {
        WebSocketSession socket = sockets.get(sessionId);
        if (socket != null && socket.isOpen()) {
            try {
                socket.close(new CloseStatus(1008, reason));
            } catch (Exception ignored) {
                // SessionDisconnectEvent handles final cleanup.
            }
        }
    }

    private record SessionIdentity(String userId, String tokenId, Instant issuedAt) {}
}
