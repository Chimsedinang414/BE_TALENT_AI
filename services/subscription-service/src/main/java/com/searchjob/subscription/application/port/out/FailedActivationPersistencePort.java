package com.searchjob.subscription.application.port.out;

import com.searchjob.subscription.domain.model.FailedActivation;

import java.util.Optional;
import java.util.UUID;

public interface FailedActivationPersistencePort {
    Optional<FailedActivation> findByOrderId(UUID orderId);

    FailedActivation save(FailedActivation failedActivation);
}
