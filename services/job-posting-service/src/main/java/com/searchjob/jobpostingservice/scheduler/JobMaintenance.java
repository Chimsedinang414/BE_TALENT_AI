package com.searchjob.jobpostingservice.scheduler;

import com.searchjob.jobpostingservice.client.CompanyClient;
import com.searchjob.jobpostingservice.service.CompanyVisibilityService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "jobs.scheduling-enabled", havingValue = "true", matchIfMissing = true)
public class JobMaintenance {
    private final JdbcTemplate jdbc;
    private final CompanyClient companies;
    private final CompanyVisibilityService visibility;
    private final Clock clock;
    public JobMaintenance(JdbcTemplate jdbc, CompanyClient companies, CompanyVisibilityService visibility, Clock clock) {
        this.jdbc = jdbc;
        this.companies = companies;
        this.visibility = visibility;
        this.clock = clock;
    }
    @Scheduled(fixedDelayString = "${jobs.expiration-delay-ms:30000}", initialDelayString = "${jobs.expiration-delay-ms:30000}")
    @Transactional
    public void expire() {
        var now = Timestamp.from(clock.instant());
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
    @Scheduled(fixedDelayString = "${jobs.company-refresh-delay-ms:30000}", initialDelayString = "${jobs.company-refresh-delay-ms:30000}")
    public void refreshCompanies() {
        var now = clock.instant();
        var ids = jdbc.query("""
                SELECT DISTINCT j.company_id, v.checked_at FROM jobs.job_posts j
                LEFT JOIN jobs.company_visibility v ON v.company_id=j.company_id
                WHERE j.is_deleted=FALSE AND j.post_status IN ('ACTIVE','PAUSED') AND j.deadline > ?
                    AND (v.checked_at IS NULL OR v.checked_at < ?)
                ORDER BY v.checked_at NULLS FIRST, j.company_id LIMIT 100
                """, (rs, row) -> rs.getObject("company_id", UUID.class), Timestamp.from(now), Timestamp.from(now.minusSeconds(30)));
        for (UUID id : ids) {
            var observedAt = clock.instant();
            boolean eligible;
            try { eligible = "VERIFIED".equals(companies.getPublic(id).verificationStatus()); }
            // Transport failures do not revoke a company's existing verification.
            catch (com.searchjob.jobpostingservice.exception.JobException exception) { continue; }
            visibility.record(id, eligible, observedAt);
        }
    }
}
