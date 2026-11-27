package com.searchjob.subscription.consumer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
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
    private static final String PAYMENT_COMPLETED_EVENT = "payment.completed";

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
            JsonNode root = objectMapper.readTree(messagePayload);
            String eventType = root.hasNonNull("eventType") ? root.get("eventType").asText()
                    : (root.hasNonNull("event_type") ? root.get("event_type").asText() : null);
            if (eventType != null && !eventType.isBlank() && !PAYMENT_COMPLETED_EVENT.equalsIgnoreCase(eventType)) {
                log.debug("Ignoring non-completion payment event type: {}", eventType);
                return;
            }

            PaymentCompletedEvent event = objectMapper.treeToValue(root, PaymentCompletedEvent.class);
            if (!SUBSCRIPTION_ITEM_TYPE.equalsIgnoreCase(event.itemType())) {
                log.debug("Event itemType is {} (not SUBSCRIPTION). Skipping.", event.itemType());
                return;
            }
            if (event.userId() == null || event.itemId() == null || event.itemId().isBlank()) {
                throw new IllegalArgumentException("PaymentCompletedEvent missing required userId or itemId");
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
        } catch (JsonProcessingException e) {
            log.error("Malformed payment event JSON: {}", messagePayload, e);
            throw new IllegalArgumentException("Malformed payment event payload", e);
        } catch (RuntimeException e) {
            log.error("Failed to process payment completed event message: {}", messagePayload, e);
            throw e;
        } catch (Exception e) {
            log.error("Failed to process payment completed event message: {}", messagePayload, e);
            throw new RuntimeException("Kafka message processing failed", e);
        }
    }
}

