package com.searchjob.payment.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.application.port.in.RefundUseCases;
import com.searchjob.payment.dto.request.CompleteManualRefundRequest;
import com.searchjob.payment.dto.request.RefundRequest;
import com.searchjob.payment.dto.response.RefundResponse;
import com.searchjob.payment.entity.RefundStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionCompensationConsumerTest {

    private RecordingRefundService refundService;
    private SubscriptionCompensationConsumer consumer;

    @BeforeEach
    void setUp() {
        refundService = new RecordingRefundService();
        consumer = new SubscriptionCompensationConsumer(refundService, new ObjectMapper().findAndRegisterModules());
    }

    @Test
    @DisplayName("triggers Saga refund compensation when subscription.activation_failed is received")
    void should_trigger_compensation_for_activation_failed_event() {
        UUID orderId = UUID.randomUUID();
        String json = """
                {
                  "eventId": "%s",
                  "eventType": "subscription.activation_failed",
                  "orderId": "%s",
                  "orderCode": 12345678,
                  "errorCode": "PLAN_NOT_FOUND",
                  "errorMessage": "Không tìm thấy gói ENTERPRISE"
                }
                """.formatted(UUID.randomUUID(), orderId);

        consumer.onSubscriptionEvent(json);

        assertThat(refundService.compensatedOrderId).isEqualTo(orderId);
        assertThat(refundService.compensatedOrderCode).isEqualTo(12345678L);
        assertThat(refundService.compensatedReason).contains("PLAN_NOT_FOUND");
    }

    @Test
    @DisplayName("ignores unrelated subscription events such as subscription.expired")
    void should_ignore_non_failure_subscription_events() {
        consumer.onSubscriptionEvent("{\"event_type\":\"subscription.expired\",\"payload\":{\"subscription_id\":\"123\"}}");

        assertThat(refundService.compensatedOrderId).isNull();
    }

    private static class RecordingRefundService implements RefundUseCases {
        UUID compensatedOrderId;
        Long compensatedOrderCode;
        String compensatedReason;

        @Override
        public void compensateFailedSubscription(UUID orderId, Long orderCode, String reason) {
            this.compensatedOrderId = orderId;
            this.compensatedOrderCode = orderCode;
            this.compensatedReason = reason;
        }

        @Override public RefundResponse refundOrderByAdmin(UUID orderId, UUID adminId, RefundRequest request) { return null; }
        @Override public RefundResponse completeManualRefund(UUID orderId, UUID adminId, CompleteManualRefundRequest request) { return null; }
        @Override public List<RefundResponse> getOrderRefunds(UUID orderId) { return List.of(); }
        @Override public Page<RefundResponse> getRefundsForAdmin(RefundStatus status, Pageable pageable) { return Page.empty(); }
    }
}
