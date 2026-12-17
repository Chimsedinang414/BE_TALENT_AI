package com.searchjob.subscription.adapter.in.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.application.port.in.SubscriptionUseCase;
import com.searchjob.subscription.dto.event.PaymentCompletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;

/**
 * Inbound messaging adapter: consumes payment completed events from Kafka.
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
    private com.searchjob.subscription.application.port.in.CompanyHotPostUseCase companyHotPosts;

    public PaymentEventConsumer(SubscriptionUseCase subscriptionUseCase, ObjectMapper objectMapper) {
        this.subscriptionUseCase = subscriptionUseCase;
        this.objectMapper = objectMapper;
    }

    public PaymentEventConsumer(SubscriptionUseCase useCase, ObjectMapper mapper,
            com.searchjob.subscription.application.port.in.CompanyHotPostUseCase hotPosts) {
        this(useCase, mapper);
        this.companyHotPosts=hotPosts;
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

            if ("payment.refunded".equalsIgnoreCase(eventType)) {
                if (companyHotPosts!=null && root.hasNonNull("orderId"))
                    companyHotPosts.refundOrder(java.util.UUID.fromString(root.get("orderId").asText()));
                return;
            }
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
            if (root.hasNonNull("companyId")) {
                var snapshot=root.path("planSnapshot");
                com.searchjob.subscription.domain.model.Plan plan=null;
                if (snapshot.isObject()) {
                    var features=new java.util.ArrayList<com.searchjob.subscription.domain.model.PlanFeature>();
                    snapshot.path("features").fields().forEachRemaining(entry->features.add(
                            new com.searchjob.subscription.domain.model.PlanFeature(entry.getKey(),entry.getValue().asText())));
                    plan=new com.searchjob.subscription.domain.model.Plan(
                            java.util.UUID.fromString(snapshot.path("id").asText()),snapshot.path("code").asText(),
                            snapshot.path("name").asText(),null,new java.math.BigDecimal(snapshot.path("price").asText()),
                            snapshot.path("currency").asText(),snapshot.path("durationDays").asInt(),true,features);
                }
                subscriptionUseCase.activateCompanySubscription(java.util.UUID.fromString(root.get("companyId").asText()),
                        event.userId(),event.userEmail(),event.itemId(),event.orderId(),event.timestamp(),plan);
            } else {
                subscriptionUseCase.activateSubscription(
                        event.userId(), event.userEmail(), event.itemId(), event.orderId(), event.timestamp());
            }
            log.info("Subscription activated for order={}", event.orderCode());

        } catch (JsonProcessingException e) {
            // Malformed JSON — throw IllegalArgumentException so Kafka doesn't retry [Fix]
            log.error("Malformed payment event JSON (payloadLength={})",
                    messagePayload != null ? messagePayload.length() : 0, e);
            throw new IllegalArgumentException("Malformed payment event payload", e);
        } catch (IllegalArgumentException e) {
            throw e; // Re-throw as-is for Kafka non-retryable policy
        } catch (RuntimeException e) {
            log.error("Failed to process payment completed event", e);
            throw e;
        }
    }
}
