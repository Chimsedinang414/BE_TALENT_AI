package com.searchjob.payment.domain.model;

import java.math.BigDecimal;
import java.util.Map;

/** Aggregated payment revenue and order status statistics. */
public record PaymentStatistics(
        BigDecimal totalRevenue,
        long totalOrders,
        long paidOrders,
        long pendingOrders,
        long cancelledOrders,
        long failedOrders,
        long refundedOrders,
        long refundPendingOrders,
        Map<String, BigDecimal> revenueByProvider
) {
    public PaymentStatistics {
        totalRevenue = totalRevenue != null ? totalRevenue : BigDecimal.ZERO;
        revenueByProvider = revenueByProvider != null ? Map.copyOf(revenueByProvider) : Map.of();
    }
}
