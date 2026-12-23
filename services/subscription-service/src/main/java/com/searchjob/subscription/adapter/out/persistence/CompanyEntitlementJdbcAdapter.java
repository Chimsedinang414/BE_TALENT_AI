package com.searchjob.subscription.adapter.out.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.adapter.out.messaging.SubscriptionOutboxPublisher;
import com.searchjob.subscription.application.port.out.CompanyEntitlementPort;
import com.searchjob.subscription.domain.model.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Uses the same datasource/transaction as subscription JPA repositories. */
@Component
public class CompanyEntitlementJdbcAdapter implements CompanyEntitlementPort {
  private final JdbcTemplate jdbc;
  private final ObjectMapper mapper;
  private final ApplicationEventPublisher eventPublisher;

  public CompanyEntitlementJdbcAdapter(JdbcTemplate jdbc, ObjectMapper mapper) {
    this(jdbc, mapper, null);
  }

  @Autowired
  public CompanyEntitlementJdbcAdapter(
      JdbcTemplate jdbc,
      ObjectMapper mapper,
      @Autowired(required = false) ApplicationEventPublisher eventPublisher) {
    this.jdbc = jdbc;
    this.mapper = mapper;
    this.eventPublisher = eventPublisher;
  }

  @Override
  public void lockOrder(UUID orderId) {
    jdbc.update(
        "INSERT INTO subscription.order_locks(order_id) VALUES (?) ON CONFLICT DO NOTHING",
        orderId);
    jdbc.queryForObject(
        "SELECT order_id FROM subscription.order_locks WHERE order_id=? FOR UPDATE",
        UUID.class,
        orderId);
  }

  @Override
  public void lockCompany(UUID companyId, UUID userId) {
    jdbc.update(
        "INSERT INTO subscription.company_accounts(company_id,user_id) VALUES (?,?) ON CONFLICT DO"
            + " NOTHING",
        companyId,
        userId);
    var owners =
        jdbc.queryForList(
            "SELECT user_id FROM subscription.company_accounts WHERE company_id=? FOR UPDATE",
            UUID.class,
            companyId);
    if (owners.isEmpty())
      throw new IllegalStateException("Company entitlement account has not been provisioned");
    if (userId != null && owners.getFirst() == null)
      jdbc.update(
          "UPDATE subscription.company_accounts SET user_id=? WHERE company_id=?",
          userId,
          companyId);
    else if (userId != null && !userId.equals(owners.getFirst()))
      throw new IllegalArgumentException(
          "Company ownership changed; entitlement transfer requires reconciliation");
  }

  @Override
  public Optional<UUID> companyAccountOwner(UUID companyId) {
    return jdbc
        .queryForList(
            "SELECT user_id FROM subscription.company_accounts WHERE company_id=?",
            UUID.class,
            companyId)
        .stream()
        .filter(Objects::nonNull)
        .findFirst();
  }

  @Override
  public Optional<UUID> activeSubscription(UUID companyId, Instant now) {
    return jdbc
        .queryForList(
            "SELECT id FROM subscription.subscriptions WHERE company_id=? AND status='ACTIVE' AND"
                + " expires_at>? ORDER BY expires_at DESC",
            UUID.class,
            companyId,
            Timestamp.from(now))
        .stream()
        .findFirst();
  }

  @Override
  public Optional<SubscriptionPeriod> currentPeriod(UUID subscriptionId, Instant now) {
    return jdbc
        .query(
            "SELECT * FROM subscription.periods WHERE subscription_id=? AND status='VALID' AND"
                + " starts_at<=? AND ends_at>? ORDER BY starts_at DESC LIMIT 1",
            (rs, n) -> period(rs),
            subscriptionId,
            Timestamp.from(now),
            Timestamp.from(now))
        .stream()
        .findFirst();
  }

  @Override
  public boolean hasPeriods(UUID subscriptionId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM subscription.periods WHERE subscription_id=?)",
            Boolean.class,
            subscriptionId));
  }

  @Override
  public Optional<SubscriptionPeriod> periodByOrder(UUID orderId) {
    return jdbc
        .query(
            "SELECT * FROM subscription.periods WHERE order_id=?", (rs, n) -> period(rs), orderId)
        .stream()
        .findFirst();
  }

  @Override
  public boolean legacyOrderProcessed(UUID orderId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM subscription.processed_events WHERE event_key=?)",
            Boolean.class,
            "payment.completed:order:" + orderId));
  }

  @Override
  public Optional<Instant> lastValidEnd(UUID subscriptionId) {
    Timestamp end =
        jdbc.queryForObject(
            "SELECT max(ends_at) FROM subscription.periods WHERE subscription_id=? AND"
                + " status='VALID'",
            Timestamp.class,
            subscriptionId);
    return Optional.ofNullable(end).map(Timestamp::toInstant);
  }

  @Override
  public void savePeriod(SubscriptionPeriod p) {
    jdbc.update(
        """
INSERT INTO subscription.periods(id,subscription_id,company_id,order_id,plan_snapshot,starts_at,ends_at,hot_limit,hot_used,status)
VALUES (?,?,?,?,CAST(? AS jsonb),?,?,?,?,?)
ON CONFLICT(id) DO UPDATE SET hot_used=EXCLUDED.hot_used,status=EXCLUDED.status
""",
        p.id(),
        p.subscriptionId(),
        p.companyId(),
        p.orderId(),
        json(p.plan()),
        Timestamp.from(p.startsAt()),
        Timestamp.from(p.endsAt()),
        p.hotLimit(),
        p.hotUsed(),
        p.status());
  }

  @Override
  public List<HotPostGrant> revokePeriods(UUID subscriptionId) {
    jdbc.update(
        "UPDATE subscription.periods SET status='REVOKED' WHERE subscription_id=?", subscriptionId);
    var grants =
        jdbc.query(
            "UPDATE subscription.hot_grants SET status='REVOKED' WHERE subscription_id=? AND"
                + " status='GRANTED' RETURNING *",
            (rs, n) -> grant(rs),
            subscriptionId);
    return grants;
  }

  @Override
  public List<HotPostGrant> revokeOrder(UUID orderId) {
    jdbc.update("UPDATE subscription.periods SET status='REVOKED' WHERE order_id=?", orderId);
    return jdbc.query(
        "UPDATE subscription.hot_grants SET status='REVOKED' WHERE period_id IN (SELECT id FROM"
            + " subscription.periods WHERE order_id=?) AND status='GRANTED' RETURNING *",
        (rs, n) -> grant(rs),
        orderId);
  }

  @Override
  public boolean isRefunded(UUID orderId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM subscription.refunded_orders WHERE order_id=?)",
            Boolean.class,
            orderId));
  }

  @Override
  public void recordRefund(UUID orderId) {
    jdbc.update(
        "INSERT INTO subscription.refunded_orders(order_id) VALUES (?) ON CONFLICT DO NOTHING",
        orderId);
  }

  @Override
  public Optional<HotPostReceipt> receipt(UUID requestId) {
    return jdbc
        .query(
            "SELECT * FROM subscription.hot_requests WHERE request_id=?",
            (rs, n) ->
                new HotPostReceipt(
                    uuid(rs, "request_id"),
                    uuid(rs, "company_id"),
                    uuid(rs, "job_id"),
                    uuid(rs, "grant_id"),
                    rs.getString("error_code")),
            requestId)
        .stream()
        .findFirst();
  }

  @Override
  public void saveReceipt(HotPostReceipt r) {
    jdbc.update(
        "INSERT INTO subscription.hot_requests(request_id,company_id,job_id,grant_id,error_code)"
            + " VALUES (?,?,?,?,?)",
        r.requestId(),
        r.companyId(),
        r.jobId(),
        r.grantId(),
        r.errorCode());
  }

  @Override
  public Optional<HotPostGrant> grant(UUID grantId) {
    return jdbc
        .query("SELECT * FROM subscription.hot_grants WHERE id=?", (rs, n) -> grant(rs), grantId)
        .stream()
        .findFirst();
  }

  @Override
  public Optional<HotPostGrant> grantForJob(UUID periodId, UUID jobId) {
    return jdbc
        .query(
            "SELECT * FROM subscription.hot_grants WHERE period_id=? AND job_id=? AND"
                + " status='GRANTED'",
            (rs, n) -> grant(rs),
            periodId,
            jobId)
        .stream()
        .findFirst();
  }

  @Override
  public void saveGrant(HotPostGrant g) {
    jdbc.update(
        "INSERT INTO"
            + " subscription.hot_grants(id,company_id,period_id,subscription_id,job_id,expires_at,status)"
            + " VALUES (?,?,?,?,?,?,?)",
        g.id(),
        g.companyId(),
        g.periodId(),
        g.subscriptionId(),
        g.jobId(),
        Timestamp.from(g.expiresAt()),
        g.status());
  }

  @Override
  public void releaseGrant(UUID grantId) {
    // The grant transition and decrement are atomic, so duplicate compensation cannot create
    // credits.
    var periods =
        jdbc.queryForList(
            "UPDATE subscription.hot_grants SET status='RELEASED' WHERE id=? AND status='GRANTED'"
                + " RETURNING period_id",
            UUID.class,
            grantId);
    for (UUID period : periods)
      jdbc.update(
          "UPDATE subscription.periods SET hot_used=hot_used-1 WHERE id=? AND hot_used>0", period);
  }

  @Override
  public int featureUsage(UUID periodId, String feature) {
    return jdbc
        .queryForList(
            "SELECT used FROM subscription.period_feature_usage WHERE period_id=? AND"
                + " feature_key=?",
            Integer.class,
            periodId,
            feature)
        .stream()
        .findFirst()
        .orElse(0);
  }

  @Override
  public Map<String, Integer> featureUsages(UUID periodId, Collection<String> features) {
    if (features == null || features.isEmpty()) {
      return Map.of();
    }
    List<String> keys = features.stream().filter(Objects::nonNull).distinct().toList();
    if (keys.isEmpty()) {
      return Map.of();
    }
    String placeholders = String.join(",", Collections.nCopies(keys.size(), "?"));
    Object[] params = new Object[keys.size() + 1];
    params[0] = periodId;
    for (int i = 0; i < keys.size(); i++) {
      params[i + 1] = keys.get(i);
    }
    Map<String, Integer> usageByKey = new HashMap<>(keys.size());
    jdbc.query(
        "SELECT feature_key, used FROM subscription.period_feature_usage WHERE period_id=? AND"
            + " feature_key IN ("
            + placeholders
            + ")",
        rs -> {
          usageByKey.put(rs.getString("feature_key"), rs.getInt("used"));
        },
        params);
    return usageByKey;
  }

  @Override
  public void saveFeatureUsage(UUID periodId, String feature, int used) {
    jdbc.update(
        "INSERT INTO subscription.period_feature_usage(period_id,feature_key,used) VALUES (?,?,?)"
            + " ON CONFLICT(period_id,feature_key) DO UPDATE SET used=EXCLUDED.used",
        periodId,
        feature,
        used);
  }

  @Override
  public Optional<UsageConsumption> usageConsumption(UUID referenceId) {
    return jdbc
        .query(
            "SELECT * FROM subscription.usage_consumptions WHERE reference_id=?",
            (rs, n) ->
                new UsageConsumption(
                    rs.getObject("reference_id", UUID.class),
                    rs.getObject("company_id", UUID.class),
                    rs.getObject("period_id", UUID.class),
                    rs.getString("feature_key"),
                    rs.getInt("quantity"),
                    rs.getInt("used"),
                    rs.getInt("quota_limit"),
                    rs.getBoolean("unlimited")),
            referenceId)
        .stream()
        .findFirst();
  }

  @Override
  public void saveUsageConsumption(UsageConsumption consumption) {
    jdbc.update(
        "INSERT INTO subscription.usage_consumptions(reference_id,company_id,period_id,feature_key,"
            + "quantity,used,quota_limit,unlimited) VALUES (?,?,?,?,?,?,?,?)",
        consumption.referenceId(),
        consumption.companyId(),
        consumption.periodId(),
        consumption.featureKey(),
        consumption.quantity(),
        consumption.used(),
        consumption.limit(),
        consumption.unlimited());
  }

  @Override
  public void enqueue(String type, UUID key, Map<String, Object> payload) {
    var envelope = new LinkedHashMap<String, Object>();
    envelope.put("eventId", UUID.randomUUID());
    envelope.put("eventType", type);
    envelope.put("timestamp", Instant.now());
    envelope.put("payload", payload);
    jdbc.update(
        "INSERT INTO subscription.outbox(aggregate_id,event_type,payload) VALUES (?,?,CAST(? AS"
            + " jsonb))",
        key.toString(),
        type,
        json(envelope));
    if (eventPublisher != null) {
      eventPublisher.publishEvent(new SubscriptionOutboxPublisher.OutboxEnqueuedEvent());
    }
  }

  private SubscriptionPeriod period(ResultSet rs) throws SQLException {
    try {
      return new SubscriptionPeriod(
          uuid(rs, "id"),
          uuid(rs, "subscription_id"),
          uuid(rs, "company_id"),
          uuid(rs, "order_id"),
          mapper.readValue(rs.getString("plan_snapshot"), Plan.class),
          rs.getTimestamp("starts_at").toInstant(),
          rs.getTimestamp("ends_at").toInstant(),
          rs.getInt("hot_limit"),
          rs.getInt("hot_used"),
          rs.getString("status"));
    } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
      throw new IllegalStateException("Invalid persisted plan snapshot", ex);
    }
  }

  private HotPostGrant grant(ResultSet rs) throws SQLException {
    return new HotPostGrant(
        uuid(rs, "id"),
        uuid(rs, "company_id"),
        uuid(rs, "period_id"),
        uuid(rs, "subscription_id"),
        uuid(rs, "job_id"),
        rs.getTimestamp("expires_at").toInstant(),
        rs.getString("status"));
  }

  private UUID uuid(ResultSet rs, String name) throws SQLException {
    return rs.getObject(name, UUID.class);
  }

  private String json(Object value) {
    try {
      return mapper.writeValueAsString(value);
    } catch (Exception ex) {
      throw new IllegalStateException("Could not serialize entitlement payload", ex);
    }
  }
}
