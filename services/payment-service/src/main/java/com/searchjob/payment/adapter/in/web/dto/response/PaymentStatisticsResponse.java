package com.searchjob.payment.adapter.in.web.dto.response;

import com.searchjob.payment.domain.model.PaymentStatistics;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.Map;

@Schema(description = "Báo cáo thống kê doanh thu và đơn hàng thanh toán")
public record PaymentStatisticsResponse(
        @Schema(description = "Tổng doanh thu thực nhận từ các đơn PAID (VND)", example = "150000000.00")
        BigDecimal totalRevenue,

        @Schema(description = "Tổng số đơn hàng trong toàn hệ thống", example = "350")
        long totalOrders,

        @Schema(description = "Số đơn thanh toán thành công", example = "280")
        long paidOrders,

        @Schema(description = "Số đơn đang chờ thanh toán", example = "45")
        long pendingOrders,

        @Schema(description = "Số đơn đã bị hủy", example = "15")
        long cancelledOrders,

        @Schema(description = "Số đơn thanh toán thất bại", example = "10")
        long failedOrders,

        @Schema(description = "Số đơn đã hoàn tiền", example = "3")
        long refundedOrders,

        @Schema(description = "Số đơn đang chờ xử lý hoàn tiền", example = "2")
        long refundPendingOrders,

        @Schema(description = "Phân bổ doanh thu theo từng cổng thanh toán")
        Map<String, BigDecimal> revenueByProvider
) {
    public PaymentStatisticsResponse(BigDecimal totalRevenue,
                                     long totalOrders,
                                     long paidOrders,
                                     long pendingOrders,
                                     long cancelledOrders,
                                     long failedOrders,
                                     Map<String, BigDecimal> revenueByProvider) {
        this(totalRevenue, totalOrders, paidOrders, pendingOrders, cancelledOrders, failedOrders, 0L, 0L, revenueByProvider);
    }

    public static PaymentStatisticsResponse from(PaymentStatistics stats) {
        return new PaymentStatisticsResponse(
                stats.totalRevenue(),
                stats.totalOrders(),
                stats.paidOrders(),
                stats.pendingOrders(),
                stats.cancelledOrders(),
                stats.failedOrders(),
                stats.refundedOrders(),
                stats.refundPendingOrders(),
                stats.revenueByProvider()
        );
    }
}
