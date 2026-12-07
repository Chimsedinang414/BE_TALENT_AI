package com.searchjob.application.usecase.model;

import com.searchjob.application.domain.ApplicationException;
import java.time.*;
import java.util.List;

public final class RecruiterStatistics {
    private RecruiterStatistics() {}
    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public record Summary(long totalApplications, long reviewing, long hired, long rejected) {}
    public record Bucket(LocalDate date, long count) {}
    public record Counts(long totalApplications, List<Bucket> buckets) {}
    public record Trends(String period, String interval, String timezone, Instant from, Instant to,
                         long totalApplications, List<Bucket> buckets) {}

    public enum Period {
        ONE_MONTH("1m", 1), TWO_MONTHS("2m", 2), THREE_MONTHS("3m", 3),
        SIX_MONTHS("6m", 6), ONE_YEAR("1y", 12), ALL("all", 0);

        private final String value;
        private final int months;
        Period(String value, int months) { this.value = value; this.months = months; }
        public String value() { return value; }
        public boolean daily() { return this == ONE_MONTH; }
        public String interval() { return daily() ? "day" : "month"; }
        public LocalDate start(LocalDate today) {
            return this == ALL ? null : today.withDayOfMonth(1).minusMonths(months - 1L);
        }
        public static Period parse(String value) {
            for (var period : values()) if (period.value.equals(value)) return period;
            throw new ApplicationException(ApplicationException.Kind.INVALID_INPUT, "VALIDATION_FAILED",
                    "period must be one of: 1m, 2m, 3m, 6m, 1y, all");
        }
    }
}
