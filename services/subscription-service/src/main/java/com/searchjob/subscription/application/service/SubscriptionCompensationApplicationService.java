package com.searchjob.subscription.application.service;

import com.searchjob.subscription.application.port.in.RecordFailedActivationCommand;
import com.searchjob.subscription.application.port.in.SubscriptionCompensationUseCase;
import com.searchjob.subscription.application.port.out.CompensationOutboxPort;
import com.searchjob.subscription.application.port.out.FailedActivationPersistencePort;
import com.searchjob.subscription.domain.model.FailedActivation;
import com.searchjob.subscription.domain.model.SubscriptionActivationFailed;

import java.time.Instant;
import java.util.UUID;

public class SubscriptionCompensationApplicationService implements SubscriptionCompensationUseCase {

    private static final String SUBSCRIPTION_ITEM_TYPE = "SUBSCRIPTION";

    private final FailedActivationPersistencePort failedActivationPort;
    private final CompensationOutboxPort outboxPort;

    public SubscriptionCompensationApplicationService(FailedActivationPersistencePort failedActivationPort,
                                                       CompensationOutboxPort outboxPort) {
        this.failedActivationPort = failedActivationPort;
        this.outboxPort = outboxPort;
    }

    @Override
    public void recordFailedActivation(RecordFailedActivationCommand command) {
        if (command.itemType() != null && !SUBSCRIPTION_ITEM_TYPE.equalsIgnoreCase(command.itemType())) {
            return;
        }
        if (command.orderId() != null && failedActivationPort.findByOrderId(command.orderId()).isPresent()) {
            return;
        }

        String itemType = command.itemType() != null ? command.itemType() : SUBSCRIPTION_ITEM_TYPE;
        String rawPayload = command.rawPayload() != null ? command.rawPayload() : "";
        String status = command.orderId() != null ? "COMPENSATION_REQUESTED" : "DLQ_UNPARSEABLE";
        failedActivationPort.save(new FailedActivation(
                UUID.randomUUID(), command.orderId(), command.orderCode(), command.userId(), command.itemId(),
                command.amount(), command.currency(), command.paymentProvider(), command.errorCode(),
                command.errorMessage(), rawPayload, status));

        if (command.orderId() == null) {
            return;
        }
        outboxPort.enqueue(new SubscriptionActivationFailed(
                UUID.randomUUID(), Instant.now(), command.orderId(), command.orderCode(), command.userId(),
                itemType, command.itemId(), command.amount(), command.currency(), command.paymentProvider(),
                command.errorCode(), command.errorMessage()));
    }
}
