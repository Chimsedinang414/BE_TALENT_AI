package com.searchjob.subscription.adapter.out.persistence.repository;

import com.searchjob.subscription.adapter.out.persistence.entity.FailedActivation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface FailedActivationRepository extends JpaRepository<FailedActivation, UUID> {
    Optional<FailedActivation> findByOrderId(UUID orderId);
}
