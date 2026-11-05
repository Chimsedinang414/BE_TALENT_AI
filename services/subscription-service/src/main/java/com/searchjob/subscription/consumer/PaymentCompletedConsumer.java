package com.searchjob.subscription.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.dto.event.PaymentCompletedEvent;
import com.searchjob.subscription.service.SubscriptionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class PaymentCompletedConsumer {

    private static final Logger log = LoggerFactory.getLogger(PaymentCompletedConsumer.class);
    private static final String SUBSCRIPTION_ITEM_TYPE = "SUBSCRIPTION";

    private final SubscriptionService subscriptionService;
    private final ObjectMapper objectMapper;

    public PaymentCompletedConsumer(SubscriptionService subscriptionService, ObjectMapper objectMapper) {
        this.subscriptionService = subscriptionService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${subscription.kafka.payment-topic:searchjob.payment.events}",
                   groupId = "${spring.kafka.consumer.group-id:subscription-service-group}")
    public void onPaymentCompleted(String messagePayload) {
        log.info("Received payment event from Kafka: {}", messagePayload);
        try {
            PaymentCompletedEvent event = objectMapper.readValue(messagePayload, PaymentCompletedEvent.class);
            if (!SUBSCRIPTION_ITEM_TYPE.equalsIgnoreCase(event.itemType())) {
                log.debug("Event itemType is {} (not SUBSCRIPTION). Skipping.", event.itemType());
                return;
            }

            log.info("Processing subscription activation for user {}, plan itemId {}, orderId {}",
                    event.userId(), event.itemId(), event.orderId());

            subscriptionService.activateSubscription(
                    event.userId(),
                    event.itemId(),
                    event.orderId(),
                    event.timestamp()
            );

            log.info("Subscription successfully activated for order {}", event.orderCode());
        } catch (Exception e) {
            log.error("Failed to process payment completed event message: {}", messagePayload, e);
            throw new RuntimeException("Kafka message processing failed", e);
        }
    }
}

