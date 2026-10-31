package com.searchjob.jobpostingservice.service;

import com.searchjob.jobpostingservice.client.CompanyClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.sql.Timestamp;
import java.time.*;
import java.util.UUID;

@Service
public class CompanyVisibilityService {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final Duration ttl;
    public CompanyVisibilityService(JdbcTemplate jdbc, Clock clock,
            @Value("${jobs.company-visibility-ttl:PT2M}") Duration ttl) {
        if (ttl.isNegative() || ttl.isZero()) throw new IllegalArgumentException("Visibility TTL must be positive");
        this.jdbc = jdbc;
        this.clock = clock;
        this.ttl = ttl;
    }
    public void record(CompanyClient.Company company) {
        record(company.id(), "VERIFIED".equals(company.verificationStatus()), clock.instant());
    }
    public void record(UUID companyId, boolean eligible, Instant observedAt) {
        jdbc.update("""
                INSERT INTO jobs.company_visibility(company_id,eligible,checked_at,valid_until) VALUES (?,?,?,?)
                ON CONFLICT (company_id) DO UPDATE SET eligible=excluded.eligible,
                    checked_at=excluded.checked_at, valid_until=excluded.valid_until
                WHERE jobs.company_visibility.checked_at <= excluded.checked_at
                """, companyId, eligible, Timestamp.from(observedAt), Timestamp.from(observedAt.plus(ttl)));
    }
}
