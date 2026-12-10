package com.searchjob.subscription.adapter.in.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.subscription.domain.model.SubscriptionView;
import com.searchjob.subscription.application.port.in.SubscriptionUseCase;
import com.searchjob.subscription.dto.event.PaymentCompletedEvent;
import com.searchjob.subscription.domain.exception.PlanNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentEventConsumerTest {

    @Test
    void readsCompanyPurchaseSnapshotAndDispatchesRefunds() {
        var useCase=org.mockito.Mockito.mock(SubscriptionUseCase.class);
        var hotPosts=org.mockito.Mockito.mock(com.searchjob.subscription.application.port.in.CompanyHotPostUseCase.class);
        var listener=new PaymentEventConsumer(useCase,new ObjectMapper().findAndRegisterModules(),hotPosts);
        UUID company=UUID.randomUUID(),user=UUID.randomUUID(),order=UUID.randomUUID();
        listener.onPaymentCompleted("""
                {"eventType":"payment.completed","companyId":"%s","userId":"%s","orderId":"%s",
                 "itemType":"SUBSCRIPTION","itemId":"BASIC","planSnapshot":{
                   "id":"4a7f01c8-8924-42b7-a38f-9a489d81d290","code":"BASIC","name":"Basic",
                   "price":499000,"currency":"VND","durationDays":30,"features":{"HOT_POSTS":"10"}}}
                """.formatted(company,user,order));
        var captured=org.mockito.ArgumentCaptor.forClass(com.searchjob.subscription.domain.model.Plan.class);
        org.mockito.Mockito.verify(useCase).activateCompanySubscription(org.mockito.ArgumentMatchers.eq(company),org.mockito.ArgumentMatchers.eq(user),
                org.mockito.ArgumentMatchers.isNull(),org.mockito.ArgumentMatchers.eq("BASIC"),org.mockito.ArgumentMatchers.eq(order),org.mockito.ArgumentMatchers.isNull(),captured.capture());
        assertThat(captured.getValue().features()).contains(new com.searchjob.subscription.domain.model.PlanFeature("HOT_POSTS","10"));
        listener.onPaymentCompleted("{\"eventType\":\"payment.refunded\",\"orderId\":\""+order+"\"}");
        org.mockito.Mockito.verify(hotPosts).refundOrder(order);
    }

    private StubSubscriptionUseCase subscriptionUseCase;
    private PaymentEventConsumer consumer;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        subscriptionUseCase = new StubSubscriptionUseCase();
        objectMapper = new ObjectMapper().findAndRegisterModules();
        consumer = new PaymentEventConsumer(subscriptionUseCase, objectMapper);
    }

    @Test
    @DisplayName("should activate subscription when valid payment completed event is received")
    void should_activate_subscription_when_valid_event() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCompletedEvent event = new PaymentCompletedEvent(
                orderId, 123456L, userId, "SUBSCRIPTION",
                "4a7f01c8-8924-42b7-a38f-9a489d81d290",
                BigDecimal.valueOf(499000), "VND", UUID.randomUUID(),
                "VNPAY", "VNPAY-TXN-1", Instant.now()
        );

        consumer.onPaymentCompleted(objectMapper.writeValueAsString(event));

        assertThat(subscriptionUseCase.activatedUserId).isEqualTo(userId);
        assertThat(subscriptionUseCase.activatedPlanIdOrCode).isEqualTo("4a7f01c8-8924-42b7-a38f-9a489d81d290");
        assertThat(subscriptionUseCase.activatedOrderId).isEqualTo(orderId);
    }

    @Test
    @DisplayName("should skip activation when itemType is not SUBSCRIPTION")
    void should_skip_when_not_subscription() throws Exception {
        PaymentCompletedEvent event = new PaymentCompletedEvent(
                UUID.randomUUID(), 999999L, UUID.randomUUID(), "JOB_BOOST",
                "job-123", BigDecimal.valueOf(50000), "VND", UUID.randomUUID(),
                "VNPAY", "VNPAY-TXN-2", Instant.now()
        );

        consumer.onPaymentCompleted(objectMapper.writeValueAsString(event));

        assertThat(subscriptionUseCase.activatedUserId).isNull();
    }

    @Test
    @DisplayName("should ignore non-completion events such as payment.refunded")
    void should_ignore_payment_refunded_event() {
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

        assertThat(subscriptionUseCase.activatedUserId).isNull();
    }

    @Test
    @DisplayName("should throw IllegalArgumentException for malformed JSON poison pills")
    void should_throw_illegal_argument_for_malformed_json() {
        assertThatThrownBy(() -> consumer.onPaymentCompleted("{bad-json"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should rethrow PlanNotFoundException directly so Kafka error handler routes to DLQ")
    void should_rethrow_plan_not_found_exception() {
        subscriptionUseCase.throwPlanNotFound = true;
        PaymentCompletedEvent event = new PaymentCompletedEvent(
                UUID.randomUUID(), 123L, UUID.randomUUID(), "SUBSCRIPTION", "UNKNOWN_PLAN",
                BigDecimal.valueOf(499000), "VND", UUID.randomUUID(), "MOMO", "TXN-3", Instant.now()
        );

        assertThatThrownBy(() -> consumer.onPaymentCompleted(objectMapper.writeValueAsString(event)))
                .isInstanceOf(PlanNotFoundException.class);
    }

    private static class StubSubscriptionUseCase implements SubscriptionUseCase {
        UUID activatedUserId;
        String activatedPlanIdOrCode;
        UUID activatedOrderId;
        boolean throwPlanNotFound = false;

        @Override
        public SubscriptionView getCurrentSubscription(UUID userId) {
            return null;
        }

        @Override
        public void activateSubscription(UUID userId, String userEmail, String planIdOrCode,
                                         UUID orderId, Instant paymentTime) {
            if (throwPlanNotFound) {
                throw new PlanNotFoundException("Not found: " + planIdOrCode);
            }
            this.activatedUserId = userId;
            this.activatedPlanIdOrCode = planIdOrCode;
            this.activatedOrderId = orderId;
        }

        @Override
        public int expireOverdueSubscriptions() {
            return 0;
        }
    }
}
