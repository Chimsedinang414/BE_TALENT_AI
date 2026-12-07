package com.searchjob.application.cqrs;

import com.searchjob.application.infrastructure.search.*;
import com.searchjob.application.usecase.boundary.GetRecruiterApplicationTrends;
import com.searchjob.application.usecase.gateway.ProfileGateway;
import com.searchjob.application.usecase.interactor.GetRecruiterApplicationTrendsInteractor;
import com.searchjob.application.usecase.model.RecruiterStatistics.Bucket;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="APP_TEST_ELASTICSEARCH_URL", matches=".+")
class RecruiterStatisticsElasticsearchIntegrationTests {
    final UUID company = UUID.randomUUID();
    final Instant now = Instant.parse("2026-12-07T05:00:00Z");
    ElasticsearchProjectionClient elastic;
    ElasticsearchApplicationQueries queries;

    @BeforeEach void seedIsolatedIndices() {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        elastic = new ElasticsearchProjectionClient(new ObjectMapper(), System.getenv("APP_TEST_ELASTICSEARCH_URL"), "",
                Duration.ofSeconds(15), "application_qa_stats_" + suffix, "application_qa_stats_history_" + suffix);
        elastic.initialize(); queries = new ElasticsearchApplicationQueries(elastic, new ObjectMapper());
        seed(company, "reviewing", "2026-10-31T16:59:59.999999Z", false);
        seed(company, "submitted", "2026-10-31T17:00:00Z", false);
        seed(company, "shortlisted", "2026-11-30T16:59:59.999999Z", false);
        seed(company, "reviewing", "2026-11-30T17:00:00Z", false);
        seed(company, "hired", "2026-12-01T00:00:00Z", false);
        seed(company, "rejected", "2026-12-06T17:00:00Z", false);
        seed(company, "withdrawn", "2026-12-06T16:59:59Z", false);
        seed(company, "submitted", now.toString(), false);
        seed(company, "offered", now.plusSeconds(1).toString(), false);
        seed(UUID.randomUUID(), "hired", "2026-12-01T00:00:00Z", false);
        seed(company, "rejected", "2026-12-01T00:00:00Z", true);
        elastic.successful("POST", "/" + elastic.applications() + "/_refresh", null);
    }

    void seed(UUID owner, String status, String created, boolean deleted) {
        elastic.successful("PUT", "/" + elastic.applications() + "/_doc/" + UUID.randomUUID(),
                Map.of("companyId", owner.toString(), "status", status, "createdAt", created, "deleted", deleted));
    }

    @AfterEach void cleanupOnlyTestIndices() {
        if (elastic != null) {
            elastic.request("DELETE", "/" + elastic.applications(), null);
            elastic.request("DELETE", "/" + elastic.history(), null);
        }
    }

    @Test void summaryCountsCurrentStatusAcrossAllJobsAndExcludesForeignAndDeletedApplications() {
        var result = queries.recruiterSummary(company);
        assertEquals(9, result.totalApplications()); assertEquals(2, result.reviewing());
        assertEquals(1, result.hired()); assertEquals(1, result.rejected());
        assertEquals(0, queries.recruiterSummary(UUID.randomUUID()).totalApplications());
    }

    @Test void calendarAggregationsRespectVietnamBoundariesAllPeriodsAndZeroFilling() {
        var profiles = mock(ProfileGateway.class);
        when(profiles.ownCompany("token")).thenReturn(company);
        var useCase = new GetRecruiterApplicationTrendsInteractor(queries, profiles, Clock.fixed(now, ZoneOffset.UTC));
        for (var entry : Map.of("1m", 4L, "2m", 6L, "3m", 7L, "6m", 7L, "1y", 7L, "all", 7L).entrySet()) {
            var result = useCase.execute(new GetRecruiterApplicationTrends.Input("token", entry.getKey()), data -> data);
            assertEquals(entry.getValue(), result.totalApplications(), entry.getKey());
            assertEquals(result.totalApplications(), result.buckets().stream().mapToLong(Bucket::count).sum());
            if (entry.getKey().equals("1m")) {
                assertEquals(7, result.buckets().size());
                assertEquals(2, result.buckets().getFirst().count());
                assertEquals(0, result.buckets().get(1).count());
                assertEquals(1, result.buckets().get(5).count());
                assertEquals(1, result.buckets().get(6).count());
            }
            if (entry.getKey().equals("all"))
                assertEquals(List.of(1L, 2L, 4L), result.buckets().stream().map(Bucket::count).toList());
        }
        when(profiles.ownCompany("token")).thenReturn(UUID.randomUUID());
        var empty = useCase.execute(new GetRecruiterApplicationTrends.Input("token", "all"), data -> data);
        assertEquals(0, empty.totalApplications());
        assertEquals(List.of(new Bucket(LocalDate.parse("2026-12-01"), 0)), empty.buckets());
    }
}
