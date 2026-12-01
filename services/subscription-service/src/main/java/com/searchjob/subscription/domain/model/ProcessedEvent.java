package com.searchjob.subscription.domain.model;

import java.util.UUID;

public record ProcessedEvent(String eventKey, String eventType, UUID orderId, UUID subscriptionId) {}
