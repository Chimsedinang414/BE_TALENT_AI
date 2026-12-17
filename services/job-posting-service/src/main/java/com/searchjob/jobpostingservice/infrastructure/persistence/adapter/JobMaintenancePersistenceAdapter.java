package com.searchjob.jobpostingservice.infrastructure.persistence.adapter;

import com.searchjob.jobpostingservice.application.port.JobMaintenancePort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class JobMaintenancePersistenceAdapter implements JobMaintenancePort {
    private static final long DEFAULT_COMPANY_REFRESH_STALE_MS = 30_000L;
    private static final long MIN_COMPANY_REFRESH_STALE_MS = 1_000L;

    private final JdbcTemplate jdbc;
    private final long companyRefreshStaleMs;

    public JobMaintenancePersistenceAdapter(JdbcTemplate jdbc) {
        this(jdbc, DEFAULT_COMPANY_REFRESH_STALE_MS);
    }

    @Autowired
    public JobMaintenancePersistenceAdapter(
            JdbcTemplate jdbc,
            @Value("${jobs.company-refresh-stale-ms:${jobs.company-refresh-delay-ms:900000}}")
                    long companyRefreshStaleMs) {
        this.jdbc = jdbc;
        this.companyRefreshStaleMs = Math.max(MIN_COMPANY_REFRESH_STALE_MS, companyRefreshStaleMs);
    }

    public void expireDue(Instant instant) {
        var now = Timestamp.from(instant);
        jdbc.update("""
                WITH due AS (
                    SELECT job_post_id FROM jobs.job_posts
                    WHERE is_deleted=FALSE AND post_status IN ('ACTIVE','PAUSED') AND deadline <= ?
                    ORDER BY deadline,job_post_id LIMIT 100 FOR UPDATE SKIP LOCKED
                )
                UPDATE jobs.job_posts j SET post_status='EXPIRED', updated_at=?, closed_at=?,
                    close_reason='expired', version=version+1
                FROM due WHERE j.job_post_id=due.job_post_id
                """, now, now, now);
    }

    public List<UUID> companiesToRefresh(Instant now) {
        return jdbc.query("""
                SELECT DISTINCT j.company_id, v.checked_at FROM jobs.job_posts j
                LEFT JOIN jobs.company_visibility v ON v.company_id=j.company_id
                WHERE j.is_deleted=FALSE AND j.post_status IN ('ACTIVE','PAUSED') AND j.deadline > ?
                    AND (v.checked_at IS NULL OR v.checked_at < ?)
                ORDER BY v.checked_at NULLS FIRST, j.company_id LIMIT 100
                """, (rs, row) -> rs.getObject("company_id", UUID.class),
                Timestamp.from(now), Timestamp.from(now.minusMillis(companyRefreshStaleMs)));
    }
}
