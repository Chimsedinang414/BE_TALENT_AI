package com.searchjob.jobpostingservice.repository;

import com.searchjob.jobpostingservice.dto.request.JobSearchRequest;
import com.searchjob.jobpostingservice.entity.*;
import com.searchjob.jobpostingservice.service.SalaryConverter;
import jakarta.persistence.criteria.*;
import org.springframework.data.jpa.domain.Specification;
import java.time.Instant;
import java.util.Locale;

public final class JobSpecifications {
    private JobSpecifications() {}
    public static Predicate visible(From<?, JobPost> job, CriteriaQuery<?> query, CriteriaBuilder cb, Instant now) {
        var companies = query.subquery(java.util.UUID.class);
        var company = companies.from(CompanyVisibility.class);
        companies.select(company.get("companyId")).where(
                cb.equal(company.get("companyId"), job.get("companyId")),
                cb.isTrue(company.get("eligible")));
        return cb.and(cb.isFalse(job.get("isDeleted")), cb.equal(job.get("status"), PostStatus.ACTIVE),
                cb.greaterThan(job.get("deadline"), now), cb.exists(companies));
    }
    public static Specification<JobPost> visible(Instant now) {
        return (root, query, cb) -> visible(root, query, cb, now);
    }
    public static Specification<JobPost> status(PostStatus status, Instant now) {
        return (root, query, cb) -> {
            if (status == null) return cb.conjunction();
            if (status == PostStatus.EXPIRED) return cb.or(cb.equal(root.get("status"), status),
                    cb.and(root.get("status").in(PostStatus.ACTIVE, PostStatus.PAUSED), cb.lessThanOrEqualTo(root.get("deadline"), now)));
            if (status == PostStatus.ACTIVE || status == PostStatus.PAUSED)
                return cb.and(cb.equal(root.get("status"), status), cb.greaterThan(root.get("deadline"), now));
            return cb.equal(root.get("status"), status);
        };
    }
    public static Specification<JobPost> filters(JobSearchRequest filter, SalaryConverter salaryConverter) {
        boolean hasSalaryRange = filter.getSalaryMin() != null || filter.getSalaryMax() != null;
        boolean normalized = SalaryConverter.supports(filter.getSalaryCurrency());
        Long salaryMin = normalized ? salaryConverter.toVnd(filter.getSalaryMin(), filter.getSalaryCurrency(), "salaryMin") : filter.getSalaryMin();
        Long salaryMax = normalized ? salaryConverter.toVnd(filter.getSalaryMax(), filter.getSalaryCurrency(), "salaryMax") : filter.getSalaryMax();
        return (root, query, cb) -> {
            var predicates = new java.util.ArrayList<Predicate>();
            if (text(filter.getKeyword())) {
                String pattern = pattern(filter.getKeyword());
                predicates.add(cb.or(cb.like(cb.lower(root.get("title")), pattern, '\\'),
                        cb.like(cb.lower(root.get("description")), pattern, '\\')));
            }
            if (text(filter.getLocation())) predicates.add(cb.like(cb.lower(root.get("location")), pattern(filter.getLocation()), '\\'));
            if (filter.getProvinceId() != null || filter.getWardId() != null) {
                // A correlated EXISTS matches all IDs on one address and keeps pagination/counts unique.
                var subquery = query.subquery(Integer.class);
                var address = subquery.correlate(root).join("locations");
                var matches = new java.util.ArrayList<Predicate>();
                if (filter.getProvinceId() != null) matches.add(cb.equal(address.get("provinceId"), filter.getProvinceId()));
                if (filter.getWardId() != null) matches.add(cb.equal(address.get("wardId"), filter.getWardId()));
                subquery.select(cb.literal(1)).where(matches.toArray(Predicate[]::new));
                predicates.add(cb.exists(subquery));
            }
            if (filter.getCategoryId() != null) predicates.add(cb.equal(root.get("category").get("categoryId"), filter.getCategoryId()));
            if (filter.getCompanyId() != null) predicates.add(cb.equal(root.get("companyId"), filter.getCompanyId()));
            if (filter.getExperienceLevel() != null) predicates.add(cb.equal(root.get("experienceLevel"), filter.getExperienceLevel()));
            if (filter.getJobType() != null) predicates.add(cb.equal(root.get("jobType"), filter.getJobType()));
            if (filter.getWorkMode() != null) predicates.add(cb.equal(root.get("workMode"), filter.getWorkMode()));
            if (filter.getIsSalaryNegotiable() != null) predicates.add(cb.equal(root.get("isSalaryNegotiable"), filter.getIsSalaryNegotiable()));
            // With a range, USD/VND describe the input units, not the job's display currency.
            if (filter.getSalaryCurrency() != null && (!hasSalaryRange || !normalized))
                predicates.add(cb.equal(root.get("salaryCurrency"), filter.getSalaryCurrency()));
            if (hasSalaryRange) {
                predicates.add(cb.isFalse(root.get("isSalaryNegotiable")));
                if (salaryMin != null) predicates.add(cb.greaterThanOrEqualTo(root.get(normalized ? "salaryMaxVnd" : "salaryMax"), salaryMin));
                if (salaryMax != null) predicates.add(cb.lessThanOrEqualTo(root.get(normalized ? "salaryMinVnd" : "salaryMin"), salaryMax));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
    private static boolean text(String value) { return value != null && !value.isBlank(); }
    private static String pattern(String value) {
        return "%" + value.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
