package com.searchjob.company.adapter.out.persistence;

import com.searchjob.company.adapter.out.persistence.entity.Company;
import com.searchjob.company.application.dto.request.CompanySearchRequest;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public class CompanySpecification {
    public static Specification<Company> filter (CompanySearchRequest request) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (request.getName() != null && !request.getName().isBlank()) {
                predicates.add(
                        cb.like(
                                cb.lower(root.get("name")),
                                "%" + request.getName().trim().toLowerCase(Locale.ROOT) + "%"
                        )
                );
            }

            // loc theo linh vuc

            if (request.getIndustryId() != null) {
                predicates.add(
                        cb.equal(
                                root.get("industry").get("id"),
                                request.getIndustryId()
                        )
                );
            }

            // loc theo dia diem

            if (request.getLocationId() != null) {
                predicates.add(
                        cb.equal(
                                root.get("location").get("id"),
                                request.getLocationId()
                        )
                );
            }

            // loc  theo so luong nhan su
            if (request.getMinSize() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("companySize"), request.getMinSize()));
            }
            if (request.getMaxSize() != null) {
                predicates.add(
                        cb.lessThanOrEqualTo(
                                root.get("companySize"),
                                request.getMaxSize()
                        )
                );
            }

            return cb.and(
                    predicates.toArray(new Predicate[0])
            );
        };
    }

}
