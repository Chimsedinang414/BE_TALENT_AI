package com.searchjob.jobpostingservice.infrastructure.messaging;

import static com.searchjob.jobpostingservice.application.exception.JobException.FailureType.*;

import com.searchjob.jobpostingservice.application.exception.JobException;
import com.searchjob.jobpostingservice.application.port.HotPostStore;
import com.searchjob.jobpostingservice.application.result.HotPostOperation;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Component
public class HotPostWorkflowJdbcAdapter implements HotPostStore {
  private final JdbcTemplate jdbc;
  private final ObjectMapper mapper;
  private final Clock clock;
  private final ApplicationEventPublisher eventPublisher;

  public HotPostWorkflowJdbcAdapter(JdbcTemplate jdbc, ObjectMapper mapper, Clock clock) {
    this(jdbc, mapper, clock, null);
  }

  @Autowired
  public HotPostWorkflowJdbcAdapter(
      JdbcTemplate jdbc,
      ObjectMapper mapper,
      Clock clock,
      @Autowired(required = false) ApplicationEventPublisher eventPublisher) {
    this.jdbc = jdbc;
    this.mapper = mapper;
    this.clock = clock;
    this.eventPublisher = eventPublisher;
  }

  @Override
  public HotPostOperation request(UUID company, UUID jobId, UUID key, Instant deadline) {
    jdbc.queryForObject(
        "SELECT job_post_id FROM jobs.job_posts WHERE job_post_id=? FOR UPDATE", UUID.class, jobId);
    var existing =
        jdbc.query(
            "SELECT * FROM jobs.hot_requests WHERE company_id=? AND idempotency_key=?",
            (rs, n) -> operation(rs),
            company,
            key);
    if (!existing.isEmpty()) {
      if (!jobId.equals(existing.getFirst().jobId()))
        throw new JobException(CONFLICT, "IDEMPOTENCY_KEY_REUSED", "Key was used for another job");
      return existing.getFirst();
    }
    var pending =
        jdbc.query(
            "SELECT * FROM jobs.hot_requests WHERE job_id=? AND status='PENDING'",
            (rs, n) -> operation(rs),
            jobId);
    if (!pending.isEmpty()) return pending.getFirst();
    if (!eligible(jobId, company))
      throw new JobException(PRECONDITION, "JOB_NOT_ACTIVE", "Job is no longer eligible");
    var current =
        jdbc.query(
            "SELECT r.* FROM jobs.hot_requests r JOIN jobs.job_posts j ON j.hot_grant_id=r.grant_id"
                + " WHERE j.job_post_id=? AND j.is_hot=true AND j.hot_until>? ORDER BY r.created_at"
                + " DESC LIMIT 1",
            (rs, n) -> operation(rs),
            jobId,
            Timestamp.from(clock.instant()));
    if (!current.isEmpty()) return current.getFirst();
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO jobs.hot_requests(request_id,company_id,job_id,idempotency_key,status) VALUES"
            + " (?,?,?,?,'PENDING')",
        id,
        company,
        jobId,
        key);
    enqueue(
        "hot_post.requested",
        company,
        Map.of("requestId", id, "companyId", company, "jobId", jobId, "deadline", deadline));
    return new HotPostOperation(id, jobId, "PENDING", null, null, null);
  }

  @Override
  public HotPostOperation latest(UUID company, UUID job) {
    return jdbc
        .query(
            "SELECT * FROM jobs.hot_requests WHERE company_id=? AND job_id=? ORDER BY created_at"
                + " DESC,request_id DESC LIMIT 1",
            (rs, n) -> operation(rs),
            company,
            job)
        .stream()
        .findFirst()
        .orElse(new HotPostOperation(null, job, "NONE", null, null, null));
  }

  @Transactional
  @CacheEvict(cacheNames = "jobSearch", allEntries = true)
  public void apply(String type, Decision d) {
    if (d.companyId() == null || d.jobId() == null)
      throw new IllegalArgumentException("Hot-post decision is missing company/job");
    // All result paths lock the job before its request, matching the HTTP mutation order.
    var job =
        jdbc.queryForList(
            "SELECT job_post_id FROM jobs.job_posts WHERE job_post_id=? AND company_id=? FOR"
                + " UPDATE",
            UUID.class,
            d.jobId(),
            d.companyId());
    if ("hot_post.revoked".equals(type)) {
      if (d.grantId() == null) throw new IllegalArgumentException("Missing revoked grant ID");
      jdbc.update(
          "INSERT INTO jobs.revoked_hot_grants(grant_id) VALUES (?) ON CONFLICT DO NOTHING",
          d.grantId());
      jdbc.update(
          "UPDATE jobs.job_posts SET is_hot=false,updated_at=now(),version=version+1 WHERE"
              + " job_post_id=? AND company_id=? AND hot_grant_id=? AND is_hot=true",
          d.jobId(),
          d.companyId(),
          d.grantId());
      jdbc.update(
          "UPDATE jobs.hot_requests SET status='REJECTED',error_code='HOT_GRANT_REVOKED' WHERE"
              + " grant_id=?",
          d.grantId());
      return;
    }
    if (d.requestId() == null) throw new IllegalArgumentException("Missing request ID");
    var requests =
        jdbc.query(
            "SELECT * FROM jobs.hot_requests WHERE request_id=? AND company_id=? AND job_id=? FOR"
                + " UPDATE",
            (rs, n) -> operation(rs),
            d.requestId(),
            d.companyId(),
            d.jobId());
    if (requests.isEmpty()) throw new IllegalArgumentException("Unknown hot-post request");
    if (!"PENDING".equals(requests.getFirst().status())) return;
    if ("hot_post.rejected".equals(type)) {
      reject(d.requestId(), d.errorCode() != null ? d.errorCode() : "HOT_POST_REJECTED");
      if (d.grantId() != null && !wasApplied(d.jobId(), d.grantId()))
        enqueue("hot_post.release_requested", d.companyId(), Map.of("grantId", d.grantId()));
      return;
    }
    if (!"hot_post.granted".equals(type)) return;
    if (d.grantId() == null || d.subscriptionId() == null || d.hotUntil() == null)
      throw new IllegalArgumentException("Incomplete grant");
    boolean revoked =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM jobs.revoked_hot_grants WHERE grant_id=?)",
                Boolean.class,
                d.grantId()));
    if (job.isEmpty()
        || revoked
        || !d.hotUntil().isAfter(clock.instant())
        || !eligible(d.jobId(), d.companyId())) {
      reject(d.requestId(), "HOT_POST_NOT_APPLIED");
      // Never refund a grant that was already applied to this job by another idempotent request.
      boolean applied = wasApplied(d.jobId(), d.grantId());
      if (!applied)
        enqueue("hot_post.release_requested", d.companyId(), Map.of("grantId", d.grantId()));
      return;
    }
    jdbc.update(
        "UPDATE jobs.job_posts SET"
            + " is_hot=true,hot_started_at=now(),hot_until=?,hot_grant_id=?,hot_subscription_id=?,updated_at=now(),version=version+1"
            + " WHERE job_post_id=? AND company_id=?",
        Timestamp.from(d.hotUntil()),
        d.grantId(),
        d.subscriptionId(),
        d.jobId(),
        d.companyId());
    jdbc.update(
        "UPDATE jobs.hot_requests SET status='GRANTED',grant_id=?,hot_until=? WHERE request_id=?",
        d.grantId(),
        Timestamp.from(d.hotUntil()),
        d.requestId());
  }

  private boolean wasApplied(UUID jobId, UUID grantId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM jobs.hot_requests WHERE job_id=? AND grant_id=? AND"
                + " status='GRANTED') OR EXISTS(SELECT 1 FROM jobs.job_posts WHERE job_post_id=?"
                + " AND hot_grant_id=?)",
            Boolean.class,
            jobId,
            grantId,
            jobId,
            grantId));
  }

  @Transactional
  public void retryPending() {
    var pending =
        jdbc.queryForList(
            "SELECT r.request_id,r.company_id,r.job_id,j.deadline FROM jobs.hot_requests r JOIN"
                + " jobs.job_posts j ON j.job_post_id=r.job_id WHERE r.status='PENDING' AND"
                + " r.last_requested_at<now()-interval '30 seconds' ORDER BY r.last_requested_at"
                + " LIMIT 50 FOR UPDATE OF r SKIP LOCKED");
    for (var row : pending) {
      UUID company = (UUID) row.get("company_id");
      enqueue(
          "hot_post.requested",
          company,
          Map.of(
              "requestId",
              row.get("request_id"),
              "companyId",
              company,
              "jobId",
              row.get("job_id"),
              "deadline",
              ((Timestamp) row.get("deadline")).toInstant()));
      jdbc.update(
          "UPDATE jobs.hot_requests SET last_requested_at=now() WHERE request_id=?",
          row.get("request_id"));
    }
  }

  @Transactional
  @CacheEvict(cacheNames = "jobSearch", allEntries = true)
  public void expireHotFlags() {
    // Hiding/pausing only suppresses visibility. Preserve the grant so resuming an
    // eligible job restores hot display until its original expiry, without new usage.
    jdbc.update(
        "UPDATE jobs.job_posts SET is_hot=false,updated_at=now(),version=version+1 WHERE"
            + " is_hot=true AND (hot_until<=now() OR deadline<=now() OR is_deleted=true OR"
            + " post_status IN ('CLOSED','EXPIRED'))");
  }

  private boolean eligible(UUID job, UUID company) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
SELECT EXISTS(SELECT 1 FROM jobs.job_posts j WHERE j.job_post_id=? AND j.company_id=?
AND j.post_status='ACTIVE' AND j.is_deleted=false AND j.deadline>?
AND EXISTS(SELECT 1 FROM jobs.company_visibility c WHERE c.company_id=j.company_id AND c.eligible=true AND c.company_status='ACTIVE')
AND NOT EXISTS(SELECT 1 FROM jobs.user_visibility u WHERE u.user_id=j.created_by AND u.locked=true))
""",
            Boolean.class,
            job,
            company,
            Timestamp.from(clock.instant())));
  }

  private void reject(UUID request, String code) {
    jdbc.update(
        "UPDATE jobs.hot_requests SET status='REJECTED',error_code=? WHERE request_id=?",
        code,
        request);
  }

  private void enqueue(String type, UUID company, Map<String, Object> payload) {
    var envelope =
        Map.of(
            "eventId",
            UUID.randomUUID(),
            "eventType",
            type,
            "timestamp",
            clock.instant(),
            "payload",
            payload);
    jdbc.update(
        "INSERT INTO jobs.hot_outbox(event_type,company_id,payload) VALUES (?,?,CAST(? AS jsonb))",
        type,
        company,
        mapper.writeValueAsString(envelope));
    if (eventPublisher != null) {
      eventPublisher.publishEvent(new HotPostOutboxRelay.OutboxEnqueuedEvent());
    }
  }

  private HotPostOperation operation(ResultSet rs) throws SQLException {
    Timestamp until = rs.getTimestamp("hot_until");
    return new HotPostOperation(
        rs.getObject("request_id", UUID.class),
        rs.getObject("job_id", UUID.class),
        rs.getString("status"),
        rs.getString("error_code"),
        rs.getObject("grant_id", UUID.class),
        until != null ? until.toInstant() : null);
  }

  @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
  public record Decision(
      UUID requestId,
      UUID companyId,
      UUID jobId,
      UUID grantId,
      UUID subscriptionId,
      Instant hotUntil,
      String errorCode) {}
}
