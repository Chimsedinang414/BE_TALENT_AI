package com.searchjob.notification.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ScheduledFuture;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class WebSocketConnectionRegistry {
    private final ConcurrentHashMap<String, Set<String>> sessionsByUser = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, WebSocketSession> sockets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ScheduledFuture<?>> expiryTasks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, SessionIdentity> identities = new ConcurrentHashMap<>();
    private final int maxSessionsPerUser;
    private final TaskScheduler scheduler;
    private final StringRedisTemplate redis;

    public WebSocketConnectionRegistry(
            @Value("${notification.websocket.max-sessions-per-user:8}") int maxSessionsPerUser,
            @Qualifier("notificationTaskScheduler") TaskScheduler scheduler,
            StringRedisTemplate redis) {
        this.maxSessionsPerUser = Math.max(1, maxSessionsPerUser);
        this.scheduler = scheduler;
        this.redis = redis;
    }

    public void track(WebSocketSession session) {
        sockets.put(session.getId(), session);
    }

    public void register(String userId, String sessionId, Instant expiresAt, String tokenId, Instant issuedAt) {
        if (userId == null || sessionId == null) throw new IllegalArgumentException("Session identity is missing");
        Set<String> sessions = sessionsByUser.computeIfAbsent(userId, ignored -> ConcurrentHashMap.newKeySet());
        synchronized (sessions) {
            if (sessions.size() >= maxSessionsPerUser) {
                throw new IllegalStateException("Maximum WebSocket sessions reached");
            }
            sessions.add(sessionId);
        }
        identities.put(sessionId, new SessionIdentity(userId, tokenId, issuedAt));
        if (expiresAt != null) {
            ScheduledFuture<?> expiry = scheduler.schedule(() -> closeExpiredSession(sessionId), expiresAt);
            if (expiry != null) expiryTasks.put(sessionId, expiry);
        }
    }

    public void unregister(String sessionId) {
        if (sessionId == null) return;
        sockets.remove(sessionId);
        identities.remove(sessionId);
        ScheduledFuture<?> expiry = expiryTasks.remove(sessionId);
        if (expiry != null) expiry.cancel(false);
        sessionsByUser.forEach((userId, sessions) -> {
            sessions.remove(sessionId);
            if (sessions.isEmpty()) sessionsByUser.remove(userId, sessions);
        });
    }

    public int activeConnections() {
        return sessionsByUser.values().stream().mapToInt(Set::size).sum();
    }

    private void closeExpiredSession(String sessionId) {
        closeSession(sessionId, "JWT expired");
    }

    @Scheduled(fixedDelayString = "${notification.websocket.revocation-check-ms:30000}")
    public void closeRevokedSessions() {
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
                if (revoked) closeSession(sessionId, "JWT revoked");
            } catch (RuntimeException ignored) {
                // Preserve active sessions through transient Redis outages; REST still checks revocation.
            }
        });
    }

    private void closeSession(String sessionId, String reason) {
        WebSocketSession session = sockets.get(sessionId);
        if (session != null && session.isOpen()) {
            try {
                session.close(new CloseStatus(1008, reason));
            } catch (Exception ignored) {
                // SessionDisconnectEvent will release the session slot when the socket closes.
            }
        }
    }

    private record SessionIdentity(String userId, String tokenId, Instant issuedAt) { }
}
