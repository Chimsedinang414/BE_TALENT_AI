package com.searchjob.application.usecase.interactor;

import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.usecase.gateway.*;
import com.searchjob.application.usecase.model.RecruiterStatistics.*;
import com.searchjob.application.usecase.model.RecruiterStatistics.Period;
import java.time.*;
import java.util.*;
import static com.searchjob.application.usecase.model.RecruiterStatistics.ZONE;

public final class GetRecruiterApplicationTrendsInteractor implements GetRecruiterApplicationTrends {
    private final ApplicationQueries applications;
    private final ProfileGateway profiles;
    private final Clock clock;

    public GetRecruiterApplicationTrendsInteractor(ApplicationQueries applications, ProfileGateway profiles, Clock clock) {
        this.applications = applications; this.profiles = profiles; this.clock = clock;
    }

    public <R> R execute(Input input, OutputBoundary<Trends, R> output) {
        var period = Period.parse(input.period());
        var company = profiles.ownCompany(input.bearer());
        var to = clock.instant();
        var today = to.atZone(ZONE).toLocalDate();
        var start = period.start(today);
        var counts = applications.recruiterApplicationCounts(company,
                start == null ? null : start.atStartOfDay(ZONE).toInstant(), to, period.daily());
        var byDate = new TreeMap<LocalDate, Long>();
        for (var bucket : counts.buckets()) byDate.put(bucket.date(), bucket.count());
        // ALL starts at the company's first application month; an empty company shows this month at zero.
        if (start == null) start = byDate.isEmpty() ? today.withDayOfMonth(1) : byDate.firstKey();
        var end = period.daily() ? today : today.withDayOfMonth(1);
        var buckets = new ArrayList<Bucket>();
        for (var date = start; !date.isAfter(end); date = period.daily() ? date.plusDays(1) : date.plusMonths(1))
            buckets.add(new Bucket(date, byDate.getOrDefault(date, 0L)));
        return output.present(new Trends(period.value(), period.interval(), ZONE.getId(),
                start.atStartOfDay(ZONE).toInstant(), to, counts.totalApplications(), List.copyOf(buckets)));
    }
}
