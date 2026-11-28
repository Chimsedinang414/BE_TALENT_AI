package com.searchjob.subscription.application.port.out;

import com.searchjob.subscription.domain.model.SubscriptionActivated;

public interface SubscriptionLifecycleOutboxPort {
    void enqueueActivated(SubscriptionActivated event);
}
