package com.searchjob.jobpostingservice.infrastructure.persistence;

import com.searchjob.jobpostingservice.application.port.UserVisibilityPort;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class UserVisibilityService implements UserVisibilityPort {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public UserVisibilityService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public boolean isLocked(UUID userId) {
        if (userId == null) {
            return false;
        }
        return Boolean.TRUE.equals(
                jdbc.queryForObject(
                        "SELECT EXISTS(SELECT 1 FROM jobs.user_visibility WHERE user_id = ? AND locked = TRUE)",
                        Boolean.class,
                        userId));
    }

    @Override
    public void setLocked(UUID userId, boolean locked) {
        if (userId == null) {
            return;
        }
        Instant now = clock.instant();
        jdbc.update("""
                INSERT INTO jobs.user_visibility(user_id, locked, updated_at) VALUES (?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET locked = excluded.locked, updated_at = excluded.updated_at
                """, userId, locked, Timestamp.from(now));
    }
}
