package com.searchjob.application.usecase;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.usecase.gateway.*;
import com.searchjob.application.usecase.interactor.*;
import com.searchjob.application.usecase.model.RecruiterStatistics.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.searchjob.application.usecase.model.RecruiterStatistics.ZONE;

class RecruiterStatisticsInteractorTests {
    final ApplicationQueries queries = mock(ApplicationQueries.class);
    final ProfileGateway profiles = mock(ProfileGateway.class);
    final UUID company = UUID.randomUUID();
    // December in Vietnam, but still November in UTC.
    final Instant now = Instant.parse("2026-11-30T18:00:00Z");
    final Clock clock = Clock.fixed(now, ZoneOffset.UTC);

    @Test void summaryUsesAuthenticatedCompanyAndPresentsAllFourCounts() {
        when(profiles.ownCompany("Bearer recruiter")).thenReturn(company);
        when(queries.recruiterSummary(company)).thenReturn(new Summary(19, 4, 3, 2));
        var useCase = new GetRecruiterSummaryInteractor(queries, profiles);
        var result = useCase.execute(new GetRecruiterSummary.Input("Bearer recruiter"), data -> data);
        assertEquals(new Summary(19, 4, 3, 2), result);
        verify(queries).recruiterSummary(company);
    }

    @ParameterizedTest
    @CsvSource({"1m,2026-12-01,1,true", "2m,2026-11-01,2,false", "3m,2026-10-01,3,false",
            "6m,2026-07-01,6,false", "1y,2026-01-01,12,false"})
    void calendarPeriodsIncludeCurrentMonthInVietnamAndFillZeroBuckets(String period, String start, int size, boolean daily) {
        var date = LocalDate.parse(start);
        var from = date.atStartOfDay(ZONE).toInstant();
        when(profiles.ownCompany("token")).thenReturn(company);
        when(queries.recruiterApplicationCounts(company, from, now, daily)).thenReturn(new Counts(0, List.of()));
        var result = new GetRecruiterApplicationTrendsInteractor(queries, profiles, clock)
                .execute(new GetRecruiterApplicationTrends.Input("token", period), data -> data);
        assertEquals(from, result.from()); assertEquals(now, result.to());
        assertEquals("Asia/Ho_Chi_Minh", result.timezone());
        assertEquals(daily ? "day" : "month", result.interval());
        assertEquals(size, result.buckets().size());
        assertEquals(date, result.buckets().getFirst().date());
        assertEquals(LocalDate.parse("2026-12-01"), result.buckets().getLast().date());
        assertTrue(result.buckets().stream().allMatch(b -> b.count() == 0));
        verify(queries).recruiterApplicationCounts(company, from, now, daily);
    }

    @Test void oneMonthHandlesLeapDayAndPreservesCountsWithoutDependingOnApplicationStatus() {
        var end = Instant.parse("2028-02-29T16:00:00Z");
        var from = Instant.parse("2028-01-31T17:00:00Z");
        when(profiles.ownCompany("token")).thenReturn(company);
        when(queries.recruiterApplicationCounts(company, from, end, true))
                .thenReturn(new Counts(8, List.of(new Bucket(LocalDate.parse("2028-02-01"), 3),
                        new Bucket(LocalDate.parse("2028-02-29"), 5))));
        var result = new GetRecruiterApplicationTrendsInteractor(queries, profiles, Clock.fixed(end, ZoneOffset.UTC))
                .execute(new GetRecruiterApplicationTrends.Input("token", "1m"), data -> data);
        assertEquals(29, result.buckets().size()); assertEquals(8, result.totalApplications());
        assertEquals(3, result.buckets().getFirst().count());
        assertEquals(0, result.buckets().get(1).count()); assertEquals(5, result.buckets().getLast().count());
    }

    @Test void allStartsAtFirstApplicationAndFillsGapsThroughCurrentMonth() {
        when(profiles.ownCompany("token")).thenReturn(company);
        when(queries.recruiterApplicationCounts(company, null, now, false))
                .thenReturn(new Counts(7, List.of(new Bucket(LocalDate.parse("2026-09-01"), 2),
                        new Bucket(LocalDate.parse("2026-11-01"), 5))));
        var result = new GetRecruiterApplicationTrendsInteractor(queries, profiles, clock)
                .execute(new GetRecruiterApplicationTrends.Input("token", "all"), data -> data);
        assertEquals(Instant.parse("2026-08-31T17:00:00Z"), result.from());
        assertEquals(List.of(2L, 0L, 5L, 0L), result.buckets().stream().map(Bucket::count).toList());
        assertEquals(7, result.totalApplications());
    }

    @Test void emptyAllReturnsCurrentMonthAtZero() {
        when(profiles.ownCompany("token")).thenReturn(company);
        when(queries.recruiterApplicationCounts(company, null, now, false)).thenReturn(new Counts(0, List.of()));
        var result = new GetRecruiterApplicationTrendsInteractor(queries, profiles, clock)
                .execute(new GetRecruiterApplicationTrends.Input("token", "all"), data -> data);
        assertEquals(List.of(new Bucket(LocalDate.parse("2026-12-01"), 0)), result.buckets());
    }

    @Test void invalidPeriodFailsBeforeCallingDependencies() {
        var useCase = new GetRecruiterApplicationTrendsInteractor(queries, profiles, clock);
        for (String value : Arrays.asList("4m", "12m", "ALL", "", null)) {
            var error = assertThrows(ApplicationException.class, () -> useCase.execute(
                    new GetRecruiterApplicationTrends.Input("token", value), data -> fail("Should not present")));
            assertEquals(ApplicationException.Kind.INVALID_INPUT, error.kind());
            assertEquals("VALIDATION_FAILED", error.code());
        }
        verifyNoInteractions(profiles, queries);
    }

    @Test void companyLookupFailureCannotFallBackToGlobalStatistics() {
        when(profiles.ownCompany("token")).thenThrow(ApplicationException.unavailable("Company"));
        assertThrows(ApplicationException.class, () -> new GetRecruiterSummaryInteractor(queries, profiles)
                .execute(new GetRecruiterSummary.Input("token"), data -> data));
        assertThrows(ApplicationException.class, () -> new GetRecruiterApplicationTrendsInteractor(queries, profiles, clock)
                .execute(new GetRecruiterApplicationTrends.Input("token", "all"), data -> data));
        verifyNoInteractions(queries);
    }
}
