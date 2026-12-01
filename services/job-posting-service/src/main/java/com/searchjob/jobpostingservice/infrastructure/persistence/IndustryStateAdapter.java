package com.searchjob.jobpostingservice.infrastructure.persistence;

import com.searchjob.jobpostingservice.application.port.IndustryStatePort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class IndustryStateAdapter implements IndustryStatePort {
    private final JdbcTemplate jdbc;
    public IndustryStateAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public void lockIndustry(Long id) {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", "jobs.industry:" + id);
    }
    public void markDeleted(Long id) {
        jdbc.update("INSERT INTO jobs.deleted_industries(industry_id) VALUES (?) ON CONFLICT DO NOTHING", id);
    }
    public boolean isDeleted(Long id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM jobs.deleted_industries WHERE industry_id = ?)", Boolean.class, id));
    }
}
