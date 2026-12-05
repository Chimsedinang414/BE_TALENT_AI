package com.searchjob.payment.adapter.in.web.dto.response;

import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

/** Mobile checkout instructions while preserving the existing web order response contract. */
@Schema(description = "Thông tin mở thanh toán trên mobile và URL checkout dự phòng")
public record MobileOrderResponse(
        @Schema(description = "Mã đơn hàng")
        UUID orderId,

        @Schema(description = "Cổng thanh toán", example = "ZALOPAY")
        String paymentProvider,

        @Schema(description = "Trạng thái đơn hàng", example = "PENDING")
        OrderStatus status,

        @Schema(description = "Hành động mobile: APP_TO_APP hoặc OPEN_URL", example = "APP_TO_APP")
        String paymentAction,

        @Schema(description = "Token ZaloPay dùng với ZPDK payOrder; chỉ có khi cổng trả token")
        String appToAppToken,

        @Schema(description = "URL checkout dự phòng nếu app thanh toán chưa cài hoặc SDK không mở được")
        String fallbackPaymentUrl,

        @Schema(description = "QR dự phòng nếu cổng trả về")
        String qrCodeUrl,

        @Schema(description = "Thời điểm order hết hạn")
        Instant expiresAt
) {
    public static MobileOrderResponse from(Order order) {
        boolean canLaunchApp = order.getStatus() == OrderStatus.PENDING
                && "ZALOPAY".equalsIgnoreCase(order.getPaymentProvider())
                && order.getAppToAppToken() != null
                && !order.getAppToAppToken().isBlank();

        return new MobileOrderResponse(
                order.getId(),
                order.getPaymentProvider(),
                order.getStatus(),
                canLaunchApp ? "APP_TO_APP" : "OPEN_URL",
                canLaunchApp ? order.getAppToAppToken() : null,
                order.getPaymentUrl(),
                order.getQrCodeUrl(),
                order.getExpiresAt()
        );
    }
}
