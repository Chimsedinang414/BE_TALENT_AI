package com.searchjob.subscription.adapter.in.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.domain.port.in.SubscriptionUseCase;
import com.searchjob.subscription.dto.event.PaymentCompletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;

/**
 * Inbound messaging adapter: consumes payment completed events from Kafka.
 * Replaces legacy {@link com.searchjob.subscription.consumer.PaymentCompletedConsumer}.
 *
 * <p>Bug fixes:
 * <ul>
 *   <li>Throws {@link IllegalArgumentException} directly for malformed payloads so the
 *       Kafka retry policy (which skips IllegalArgumentException) prevents poison pills from
 *       retrying indefinitely. The original code wrapped in IllegalStateException causing 3 retries.</li>
 * </ul>
 */
public class PaymentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventConsumer.class);
    private static final String SUBSCRIPTION_ITEM_TYPE = "SUBSCRIPTION";
    private static final String PAYMENT_COMPLETED_EVENT = "payment.completed";

    private final SubscriptionUseCase subscriptionUseCase;
    private final ObjectMapper objectMapper;

    public PaymentEventConsumer(SubscriptionUseCase subscriptionUseCase, ObjectMapper objectMapper) {
        this.subscriptionUseCase = subscriptionUseCase;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(
            topics = "${subscription.kafka.payment-topic:searchjob.payment.events}",
            groupId = "${spring.kafka.consumer.group-id:subscription-service-group}")
    public void onPaymentCompleted(String messagePayload) {
        log.info("Received payment event from Kafka");
        try {
            JsonNode root = objectMapper.readTree(messagePayload);
            String eventType = root.hasNonNull("eventType") ? root.get("eventType").asText()
                    : (root.hasNonNull("event_type") ? root.get("event_type").asText() : null);

            if (eventType != null && !eventType.isBlank()
                    && !PAYMENT_COMPLETED_EVENT.equalsIgnoreCase(eventType)) {
                log.debug("Ignoring payment event type: {}", eventType);
                return;
            }

            PaymentCompletedEvent event = objectMapper.treeToValue(root, PaymentCompletedEvent.class);
            if (!SUBSCRIPTION_ITEM_TYPE.equalsIgnoreCase(event.itemType())) {
                log.debug("Skipping non-SUBSCRIPTION itemType: {}", event.itemType());
                return;
            }
            if (event.userId() == null || event.itemId() == null || event.itemId().isBlank()) {
                // [Fix] Throw IllegalArgumentException directly so Kafka skips retrying poison pills
                throw new IllegalArgumentException(
                        "PaymentCompletedEvent missing required userId or itemId: " + messagePayload);
            }

            log.info("Activating subscription for user={}, planItemId={}, orderId={}",
                    event.userId(), event.itemId(), event.orderId());
            subscriptionUseCase.activateSubscription(
                    event.userId(), event.itemId(), event.orderId(), event.timestamp());
            log.info("Subscription activated for order={}", event.orderCode());

        } catch (JsonProcessingException e) {
            // Malformed JSON — throw IllegalArgumentException so Kafka doesn't retry [Fix]
            log.error("Malformed payment event JSON: {}", messagePayload, e);
            throw new IllegalArgumentException("Malformed payment event payload", e);
        } catch (IllegalArgumentException e) {
            throw e; // Re-throw as-is for Kafka non-retryable policy
        } catch (RuntimeException e) {
            log.error("Failed to process payment completed event", e);
            throw e;
        }
    }
}
