package com.searchjob.subscription.adapter.out.persistence.repository;

import com.searchjob.subscription.adapter.out.persistence.entity.Plan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PlanRepository extends JpaRepository<Plan, UUID> {

    Optional<Plan> findByCode(String code);

    Optional<Plan> findByCodeIgnoreCase(String code);

    List<Plan> findByIsActiveTrueOrderByPriceAsc();

    @Query("SELECT p FROM Plan p LEFT JOIN FETCH p.features WHERE p.isActive = true ORDER BY p.price ASC")
    List<Plan> findAllActiveWithFeatures();

    @Query("SELECT p FROM Plan p LEFT JOIN FETCH p.features WHERE p.id = :id")
    Optional<Plan> findByIdWithFeatures(UUID id);

    @Query("SELECT p FROM Plan p LEFT JOIN FETCH p.features WHERE UPPER(p.code) = UPPER(:code)")
    Optional<Plan> findByCodeWithFeatures(String code);
}

