package com.searchjob.payment.adapter.in.web.dto.response;

import com.searchjob.payment.domain.model.ItemType;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Thông tin chi tiết đơn hàng thanh toán")
public record OrderResponse(
        @Schema(description = "Mã UUID đơn hàng trong hệ thống", example = "65b4f02a-9e1f-4b02-a169-d419fbf3b189")
        UUID orderId,

        @Schema(description = "Mã đơn hàng định dạng số dùng để đối soát với cổng thanh toán", example = "1729482103948")
        Long orderCode,

        @Schema(description = "Mã UUID nhà tuyển dụng tạo đơn", example = "d290f1ee-6c54-4b01-90e6-d701748f0851")
        UUID userId,

        @Schema(description = "Loại sản phẩm mua", example = "SUBSCRIPTION")
        ItemType itemType,

        @Schema(description = "ID gói hoặc job", example = "4a7f01c8-8924-42b7-a38f-9a489d81d290")
        String itemId,

        @Schema(description = "Cổng thanh toán đã chọn", example = "MOMO")
        String paymentProvider,

        @Schema(description = "Số tiền thanh toán", example = "499000.00")
        BigDecimal amount,

        @Schema(description = "Đơn vị tiền tệ", example = "VND")
        String currency,

        @Schema(description = "Mô tả đơn hàng", example = "Thanh toan goi Basic")
        String description,

        @Schema(description = "Trạng thái đơn hàng", example = "PENDING")
        OrderStatus status,

        @Schema(description = "Link thanh toán do cổng đã chọn trả về", example = "https://payment-provider.example/checkout/...")
        String paymentUrl,

        @Schema(description = "Dữ liệu hoặc URL mã QR do cổng đã chọn trả về")
        String qrCodeUrl,

        @Schema(description = "Thời gian hết hạn thanh toán (ISO-8601)", example = "2026-11-01T15:45:00Z")
        Instant expiresAt,

        @Schema(description = "Thời gian tạo đơn", example = "2026-11-01T15:15:00Z")
        Instant createdAt,

        @Schema(description = "Thời gian cập nhật gần nhất", example = "2026-11-01T15:15:00Z")
        Instant updatedAt,
        UUID companyId
) {
    public static OrderResponse from(Order order) {
        return new OrderResponse(
                order.getId(),
                order.getOrderCode(),
                order.getUserId(),
                order.getItemType(),
                order.getItemId(),
                order.getPaymentProvider(),
                order.getAmount(),
                order.getCurrency(),
                order.getDescription(),
                order.getStatus(),
                order.getPaymentUrl(),
                order.getQrCodeUrl(),
                order.getExpiresAt(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.getCompanyId()
        );
    }
}
