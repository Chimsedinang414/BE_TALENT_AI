package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.adapter.out.persistence.repository.FailedActivationRepository;
import com.searchjob.subscription.application.port.out.FailedActivationPersistencePort;
import com.searchjob.subscription.domain.model.FailedActivation;

import java.util.Optional;
import java.util.UUID;

public class FailedActivationPersistenceAdapter implements FailedActivationPersistencePort {

    private final FailedActivationRepository repository;

    public FailedActivationPersistenceAdapter(FailedActivationRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<FailedActivation> findByOrderId(UUID orderId) {
        return repository.findByOrderId(orderId).map(this::toDomain);
    }

    @Override
    public FailedActivation save(FailedActivation failedActivation) {
        return toDomain(repository.save(toEntity(failedActivation)));
    }

    private FailedActivation toDomain(com.searchjob.subscription.adapter.out.persistence.entity.FailedActivation entity) {
        return new FailedActivation(entity.getId(), entity.getOrderId(), entity.getOrderCode(), entity.getUserId(),
                entity.getItemId(), entity.getAmount(), entity.getCurrency(), entity.getPaymentProvider(),
                entity.getErrorCode(), entity.getErrorMessage(), entity.getRawPayload(), entity.getStatus());
    }

    private com.searchjob.subscription.adapter.out.persistence.entity.FailedActivation toEntity(
            FailedActivation failedActivation) {
        var entity = new com.searchjob.subscription.adapter.out.persistence.entity.FailedActivation();
        entity.setId(failedActivation.id());
        entity.setOrderId(failedActivation.orderId());
        entity.setOrderCode(failedActivation.orderCode());
        entity.setUserId(failedActivation.userId());
        entity.setItemId(failedActivation.itemId());
        entity.setAmount(failedActivation.amount());
        entity.setCurrency(failedActivation.currency());
        entity.setPaymentProvider(failedActivation.paymentProvider());
        entity.setErrorCode(failedActivation.errorCode());
        entity.setErrorMessage(failedActivation.errorMessage());
        entity.setRawPayload(failedActivation.rawPayload());
        entity.setStatus(failedActivation.status());
        return entity;
    }
}
