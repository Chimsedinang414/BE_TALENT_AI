package com.searchjob.subscription.application.port.in;

public interface SubscriptionCompensationUseCase {
    void recordFailedActivation(RecordFailedActivationCommand command);
}
