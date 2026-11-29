package com.searchjob.subscription.adapter.out.persistence.repository;

import com.searchjob.subscription.adapter.out.persistence.entity.PlanFeature;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PlanFeatureRepository extends JpaRepository<PlanFeature, Long> {

    List<PlanFeature> findByPlanId(UUID planId);

    Optional<PlanFeature> findByPlanIdAndFeatureKey(UUID planId, String featureKey);
}

