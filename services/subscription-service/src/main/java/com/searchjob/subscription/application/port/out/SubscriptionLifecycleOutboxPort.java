package com.searchjob.subscription.application.port.out;

import com.searchjob.subscription.domain.model.SubscriptionActivated;
import com.searchjob.subscription.domain.model.SubscriptionExpired;

public interface SubscriptionLifecycleOutboxPort {
    void enqueueActivated(SubscriptionActivated event);
    void enqueueExpired(SubscriptionExpired event);
}
