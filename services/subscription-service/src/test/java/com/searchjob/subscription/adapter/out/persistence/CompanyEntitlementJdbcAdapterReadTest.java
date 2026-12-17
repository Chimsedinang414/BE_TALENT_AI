package com.searchjob.subscription.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Verifies the non-locking read SQL added for GET /subscriptions/me against a real JDBC engine. */
class CompanyEntitlementJdbcAdapterReadTest {

  private JdbcTemplate jdbc;
  private CompanyEntitlementJdbcAdapter adapter;

  @BeforeEach
  void setUp() {
    var dataSource =
        new DriverManagerDataSource(
            "jdbc:h2:mem:ent_read_" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
            "sa",
            "");
    jdbc = new JdbcTemplate(dataSource);
    jdbc.execute("CREATE SCHEMA subscription");
    jdbc.execute(
        "CREATE TABLE subscription.period_feature_usage(period_id UUID, feature_key VARCHAR(100),"
            + " used INT, PRIMARY KEY(period_id, feature_key))");
    jdbc.execute(
        "CREATE TABLE subscription.company_accounts(company_id UUID PRIMARY KEY, user_id UUID)");
    adapter = new CompanyEntitlementJdbcAdapter(jdbc, new ObjectMapper());
  }

  @Test
  void should_returnOnlyExistingUsagesInOneQuery_when_someFeaturesHaveNoRow() {
    UUID period = UUID.randomUUID();
    UUID otherPeriod = UUID.randomUUID();
    jdbc.update("INSERT INTO subscription.period_feature_usage VALUES (?,?,?)", period, "MAX_POSTS", 3);
    jdbc.update("INSERT INTO subscription.period_feature_usage VALUES (?,?,?)", period, "AI_MATCH", 7);
    jdbc.update("INSERT INTO subscription.period_feature_usage VALUES (?,?,?)", otherPeriod, "MAX_POSTS", 99);

    Map<String, Integer> usages =
        adapter.featureUsages(period, List.of("MAX_POSTS", "AI_MATCH", "NO_ROW", "MAX_POSTS"));

    assertThat(usages).containsEntry("MAX_POSTS", 3).containsEntry("AI_MATCH", 7);
    assertThat(usages).doesNotContainKey("NO_ROW");
    assertThat(usages.getOrDefault("NO_ROW", 0)).isZero();
  }

  @Test
  void should_matchSingleFeatureLookup_when_batchQueried() {
    UUID period = UUID.randomUUID();
    jdbc.update("INSERT INTO subscription.period_feature_usage VALUES (?,?,?)", period, "MAX_POSTS", 5);

    assertThat(adapter.featureUsages(period, List.of("MAX_POSTS")))
        .containsEntry("MAX_POSTS", adapter.featureUsage(period, "MAX_POSTS"));
    assertThat(adapter.featureUsages(period, List.of())).isEmpty();
    assertThat(adapter.featureUsages(period, null)).isEmpty();
  }

  @Test
  void should_returnOwnerWithoutLocking_and_emptyWhenMissingOrUnassigned() {
    UUID company = UUID.randomUUID();
    UUID owner = UUID.randomUUID();
    UUID unassigned = UUID.randomUUID();
    jdbc.update("INSERT INTO subscription.company_accounts VALUES (?,?)", company, owner);
    jdbc.update("INSERT INTO subscription.company_accounts VALUES (?,NULL)", unassigned);

    assertThat(adapter.companyAccountOwner(company)).contains(owner);
    assertThat(adapter.companyAccountOwner(unassigned)).isEmpty();
    assertThat(adapter.companyAccountOwner(UUID.randomUUID())).isEmpty();
  }
}
