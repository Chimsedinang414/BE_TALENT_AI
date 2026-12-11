package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.adapter.out.persistence.entity.Company;
import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public class CompanySpecification {

    public static Specification<Company> filter(CompanySearchRequest request) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), CompanyStatus.ACTIVE));

            if (request.getName() != null && !request.getName().isBlank()) {
                String pattern = "%" + escapeLike(request.getName().trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.like(cb.lower(root.get("name")), pattern, '\\'));
            }

            if (request.getIndustryId() != null) {
                predicates.add(cb.equal(root.get("industry").get("id"), request.getIndustryId()));
            }

            if (request.getLocationId() != null) {
                predicates.add(cb.equal(root.get("location").get("id"), request.getLocationId()));
            }

            if (request.getMinSize() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("companySize"), request.getMinSize()));
            }
            if (request.getMaxSize() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("companySize"), request.getMaxSize()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    public static Specification<Company> adminFilter(
            VerificationStatus verificationStatus,
            CompanyStatus status,
            String q) {
        return adminFilter(verificationStatus, status, null, q);
    }

    public static Specification<Company> adminFilter(
            VerificationStatus verificationStatus,
            CompanyStatus status,
            java.util.UUID ownerUserId,
            String q) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (verificationStatus != null) {
                predicates.add(cb.equal(root.get("verificationStatus"), verificationStatus));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (ownerUserId != null) {
                predicates.add(cb.equal(root.get("userId"), ownerUserId));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + escapeLike(q.trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, '\\'),
                        cb.like(cb.lower(root.get("taxCode")), pattern, '\\')
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static String escapeLike(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
