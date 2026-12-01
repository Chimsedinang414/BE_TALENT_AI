package com.searchjob.payment.adapter.in.web.dto.response;

import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Trạng thái thanh toán rút gọn phục vụ polling")
public record OrderStatusResponse(
        @Schema(description = "Mã UUID đơn hàng", example = "65b4f02a-9e1f-4b02-a169-d419fbf3b189")
        UUID orderId,

        @Schema(description = "Mã đơn hàng số", example = "1729482103948")
        Long orderCode,

        @Schema(description = "Trạng thái hiện tại của đơn hàng", example = "PENDING")
        OrderStatus status,

        @Schema(description = "Link thanh toán (nếu có)")
        String paymentUrl,

        @Schema(description = "Mã QR hoặc ảnh VietQR (nếu có)")
        String qrCodeUrl,

        @Schema(description = "Thời gian hết hạn thanh toán", example = "2026-11-01T15:45:00Z")
        Instant expiresAt
) {
    public static OrderStatusResponse from(Order order) {
        return new OrderStatusResponse(
                order.getId(),
                order.getOrderCode(),
                order.getStatus(),
                order.getPaymentUrl(),
                order.getQrCodeUrl(),
                order.getExpiresAt()
        );
    }
}
