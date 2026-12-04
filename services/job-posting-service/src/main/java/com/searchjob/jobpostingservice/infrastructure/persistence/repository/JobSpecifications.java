package com.searchjob.jobpostingservice.infrastructure.persistence.repository;

import com.searchjob.jobpostingservice.domain.model.PostStatus;
import com.searchjob.jobpostingservice.application.command.JobSearchRequest;
import com.searchjob.jobpostingservice.infrastructure.persistence.entity.*;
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
                cb.isTrue(company.get("eligible")),
                cb.equal(company.get("companyStatus"), "ACTIVE"));

        var lockedUsers = query.subquery(java.util.UUID.class);
        var lockedUser = lockedUsers.from(UserVisibility.class);
        lockedUsers.select(lockedUser.get("userId")).where(
                cb.equal(lockedUser.get("userId"), job.get("createdBy")),
                cb.isTrue(lockedUser.get("locked")));

        return cb.and(
                cb.isFalse(job.get("isDeleted")),
                cb.equal(job.get("status"), PostStatus.ACTIVE),
                cb.greaterThan(job.get("deadline"), now),
                cb.exists(companies),
                cb.not(cb.exists(lockedUsers)));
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
    public static Specification<JobPost> hot(JobSearchRequest filter, Instant now) {
        return (root, query, cb) -> Boolean.TRUE.equals(filter.getHotOnly())
                ? cb.and(cb.isTrue(root.get("hot")),cb.greaterThan(root.get("hotUntil"),now))
                : cb.conjunction();
    }
    public static Specification<JobPost> filters(JobSearchRequest filter) {
        return (root, query, cb) -> {
            var predicates = new java.util.ArrayList<Predicate>();
            if (text(filter.getKeyword())) {
                String pattern = pattern(filter.getKeyword());
                predicates.add(cb.or(cb.like(cb.lower(root.get("title")), pattern, '\\'),
                        cb.like(cb.lower(root.get("description")), pattern, '\\')));
            }
            if (text(filter.getLocation())) predicates.add(cb.like(cb.lower(root.get("location")), pattern(filter.getLocation()), '\\'));
            var provinceIds = new java.util.HashSet<Long>();
            if (filter.getProvinceId() != null) provinceIds.add(filter.getProvinceId());
            if (filter.getProvinceIds() != null) provinceIds.addAll(filter.getProvinceIds());
            var wardIds = new java.util.HashSet<Long>();
            if (filter.getWardId() != null) wardIds.add(filter.getWardId());
            if (filter.getWardIds() != null) wardIds.addAll(filter.getWardIds());
            if (!provinceIds.isEmpty() || filter.getDistrictId() != null || !wardIds.isEmpty()) {
                // A correlated EXISTS matches all IDs on one address and keeps pagination/counts unique.
                var subquery = query.subquery(Integer.class);
                var address = subquery.correlate(root).join("locations");
                var matches = new java.util.ArrayList<Predicate>();
                if (!provinceIds.isEmpty()) matches.add(address.get("provinceId").in(provinceIds));
                if (filter.getDistrictId() != null) matches.add(cb.equal(address.get("districtId"), filter.getDistrictId()));
                if (!wardIds.isEmpty()) matches.add(address.get("wardId").in(wardIds));
                subquery.select(cb.literal(1)).where(matches.toArray(Predicate[]::new));
                predicates.add(cb.exists(subquery));
            }
            if (filter.getCategoryId() != null) predicates.add(cb.equal(root.get("category").get("categoryId"), filter.getCategoryId()));
            if (filter.getCompanyId() != null) predicates.add(cb.equal(root.get("companyId"), filter.getCompanyId()));
            if (filter.getExperienceLevel() != null) predicates.add(cb.equal(root.get("experienceLevel"), filter.getExperienceLevel()));
            if (filter.getJobType() != null) predicates.add(cb.equal(root.get("jobType"), filter.getJobType()));
            if (filter.getWorkMode() != null) predicates.add(cb.equal(root.get("workMode"), filter.getWorkMode()));
            if (filter.getIsSalaryNegotiable() != null) predicates.add(cb.equal(root.get("isSalaryNegotiable"), filter.getIsSalaryNegotiable()));
            if (filter.getSalaryCurrency() != null) predicates.add(cb.equal(root.get("salaryCurrency"), filter.getSalaryCurrency()));
            if (filter.getSalaryMin() != null || filter.getSalaryMax() != null) {
                predicates.add(cb.isFalse(root.get("isSalaryNegotiable")));
                if (filter.getSalaryMin() != null) predicates.add(cb.greaterThanOrEqualTo(root.get("salaryMax"), filter.getSalaryMin()));
                if (filter.getSalaryMax() != null) predicates.add(cb.lessThanOrEqualTo(root.get("salaryMin"), filter.getSalaryMax()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
    public static Specification<JobPost> adminFilter(
            String q,
            java.util.UUID companyId,
            PostStatus status,
            boolean includeDeleted) {
        return (root, query, cb) -> {
            var predicates = new java.util.ArrayList<Predicate>();
            if (!includeDeleted) {
                predicates.add(cb.isFalse(root.get("isDeleted")));
            }
            if (companyId != null) {
                predicates.add(cb.equal(root.get("companyId"), companyId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (text(q)) {
                String pattern = pattern(q);
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern, '\\'),
                        cb.like(cb.lower(root.get("description")), pattern, '\\')));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static boolean text(String value) { return value != null && !value.isBlank(); }
    private static String pattern(String value) {
        return "%" + value.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
