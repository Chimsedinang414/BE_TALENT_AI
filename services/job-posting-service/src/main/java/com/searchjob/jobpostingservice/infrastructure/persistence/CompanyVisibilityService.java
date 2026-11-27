package com.searchjob.jobpostingservice.infrastructure.persistence;

import com.searchjob.jobpostingservice.infrastructure.client.CompanyClient;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.sql.Timestamp;
import java.time.*;
import java.util.UUID;

@Service
public class CompanyVisibilityService implements com.searchjob.jobpostingservice.application.port.CompanyVisibilityPort {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    public CompanyVisibilityService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }
    public void record(CompanyClient.Company company) {
        record(company.id(), "VERIFIED".equals(company.verificationStatus()), clock.instant());
    }
    public void record(UUID companyId, boolean eligible, Instant observedAt) {
        jdbc.update("""
                INSERT INTO jobs.company_visibility(company_id,eligible,checked_at) VALUES (?,?,?)
                ON CONFLICT (company_id) DO UPDATE SET eligible=excluded.eligible,
                    checked_at=excluded.checked_at
                WHERE jobs.company_visibility.checked_at <= excluded.checked_at
                """, companyId, eligible, Timestamp.from(observedAt));
    }
}
