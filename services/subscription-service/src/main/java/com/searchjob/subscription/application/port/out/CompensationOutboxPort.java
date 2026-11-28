package com.searchjob.subscription.application.port.out;

import com.searchjob.subscription.domain.model.SubscriptionActivationFailed;

public interface CompensationOutboxPort {
    void enqueue(SubscriptionActivationFailed event);
}
