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
        record(company, clock.instant());
    }

    @Override
    public void record(UUID companyId, boolean eligible, Instant observedAt) {
        jdbc.update("""
                INSERT INTO jobs.company_visibility(company_id,eligible,company_status,checked_at) VALUES (?,?,'ACTIVE',?)
                ON CONFLICT (company_id) DO UPDATE SET eligible=excluded.eligible,
                    checked_at=excluded.checked_at
                WHERE jobs.company_visibility.checked_at <= excluded.checked_at
                """, companyId, eligible, Timestamp.from(observedAt));
    }

    @Override
    public void record(UUID companyId, boolean eligible, String companyStatus, Instant observedAt) {
        String normalizedStatus = "SUSPENDED".equals(companyStatus) ? "SUSPENDED" : "ACTIVE";
        jdbc.update("""
                INSERT INTO jobs.company_visibility(company_id,eligible,company_status,checked_at) VALUES (?,?,?,?)
                ON CONFLICT (company_id) DO UPDATE SET eligible=excluded.eligible,
                    company_status=excluded.company_status,
                    checked_at=excluded.checked_at
                WHERE jobs.company_visibility.checked_at <= excluded.checked_at
                """, companyId, eligible, normalizedStatus, Timestamp.from(observedAt));
    }

    @Override
    public void recordStatus(UUID companyId, String companyStatus, Instant observedAt) {
        String normalizedStatus = "SUSPENDED".equals(companyStatus) ? "SUSPENDED" : "ACTIVE";
        // Preserve existing verification eligibility; fail-closed (eligible=false) if no row existed yet.
        jdbc.update("""
                INSERT INTO jobs.company_visibility(company_id,eligible,company_status,checked_at) VALUES (?,FALSE,?,?)
                ON CONFLICT (company_id) DO UPDATE SET company_status=excluded.company_status,
                    checked_at=excluded.checked_at
                WHERE jobs.company_visibility.checked_at <= excluded.checked_at
                """, companyId, normalizedStatus, Timestamp.from(observedAt));
    }
}
