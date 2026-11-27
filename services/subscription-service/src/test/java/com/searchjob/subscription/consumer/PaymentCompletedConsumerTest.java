package com.searchjob.subscription.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.dto.event.PaymentCompletedEvent;
import com.searchjob.subscription.service.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentCompletedConsumerTest {

    private StubSubscriptionService subscriptionService;
    private PaymentCompletedConsumer consumer;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        subscriptionService = new StubSubscriptionService();
        objectMapper = new ObjectMapper().findAndRegisterModules();
        consumer = new PaymentCompletedConsumer(subscriptionService, objectMapper);
    }

    @Test
    @DisplayName("should activate subscription when valid payment completed event is received")
    void should_activate_subscription_when_valid_event() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCompletedEvent event = new PaymentCompletedEvent(
                orderId,
                123456L,
                userId,
                "SUBSCRIPTION",
                "4a7f01c8-8924-42b7-a38f-9a489d81d290",
                BigDecimal.valueOf(499000),
                "VND",
                UUID.randomUUID(),
                "PAYOS",
                "PAYOS-TXN-1",
                Instant.now()
        );

        String json = objectMapper.writeValueAsString(event);
        consumer.onPaymentCompleted(json);

        assertThat(subscriptionService.activatedUserId).isEqualTo(userId);
        assertThat(subscriptionService.activatedPlanIdOrCode).isEqualTo("4a7f01c8-8924-42b7-a38f-9a489d81d290");
        assertThat(subscriptionService.activatedOrderId).isEqualTo(orderId);
    }

    @Test
    @DisplayName("should skip activation when itemType is not SUBSCRIPTION")
    void should_skip_when_not_subscription() throws Exception {
        PaymentCompletedEvent event = new PaymentCompletedEvent(
                UUID.randomUUID(),
                999999L,
                UUID.randomUUID(),
                "JOB_BOOST",
                "job-123",
                BigDecimal.valueOf(50000),
                "VND",
                UUID.randomUUID(),
                "PAYOS",
                "PAYOS-TXN-2",
                Instant.now()
        );

        String json = objectMapper.writeValueAsString(event);
        consumer.onPaymentCompleted(json);

        assertThat(subscriptionService.activatedUserId).isNull();
    }

    @Test
    @DisplayName("should ignore non-completion events such as payment.refunded even if itemType is SUBSCRIPTION")
    void should_ignore_payment_refunded_event() throws Exception {
        String refundedJson = """
                {
                  "eventId": "%s",
                  "eventType": "payment.refunded",
                  "orderId": "%s",
                  "userId": "%s",
                  "itemType": "SUBSCRIPTION",
                  "itemId": "BASIC"
                }
                """.formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        consumer.onPaymentCompleted(refundedJson);

        assertThat(subscriptionService.activatedUserId).isNull();
    }

    @Test
    @DisplayName("should rethrow PlanNotFoundException directly so Kafka error handler routes to DLQ immediately")
    void should_rethrow_plan_not_found_exception() {
        subscriptionService.throwPlanNotFound = true;
        PaymentCompletedEvent event = new PaymentCompletedEvent(
                UUID.randomUUID(), 123L, UUID.randomUUID(), "SUBSCRIPTION", "UNKNOWN_PLAN",
                BigDecimal.valueOf(499000), "VND", UUID.randomUUID(), "MOMO", "TXN-3", Instant.now()
        );

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        consumer.onPaymentCompleted(objectMapper.writeValueAsString(event)))
                .isInstanceOf(com.searchjob.subscription.exception.PlanNotFoundException.class);
    }

    private static class StubSubscriptionService extends SubscriptionService {
        UUID activatedUserId;
        String activatedPlanIdOrCode;
        UUID activatedOrderId;
        boolean throwPlanNotFound = false;

        public StubSubscriptionService() {
            super(null, null, null, null);
        }

        @Override
        public com.searchjob.subscription.entity.Subscription activateSubscription(
                UUID userId, String planIdOrCode, UUID orderId, Instant paymentTime) {
            if (throwPlanNotFound) {
                throw new com.searchjob.subscription.exception.PlanNotFoundException("Not found: " + planIdOrCode);
            }
            this.activatedUserId = userId;
            this.activatedPlanIdOrCode = planIdOrCode;
            this.activatedOrderId = orderId;
            return null;
        }
    }
}

