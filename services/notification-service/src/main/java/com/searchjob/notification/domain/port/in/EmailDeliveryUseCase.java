package com.searchjob.notification.domain.port.in;

import com.searchjob.notification.entity.EmailDelivery;
import com.searchjob.notification.entity.Notification;

/**
 * Inbound port: asynchronous email delivery decoupled from Kafka ingestion.
 */
public interface EmailDeliveryUseCase {

    EmailDelivery enqueueAndDispatch(Notification notification, String eventKey);

    void processDelivery(String deliveryId);

    int retryPendingDeliveries();
}
