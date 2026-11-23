package com.searchjob.payment.controller;

import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.dto.response.ErrorResponse;
import com.searchjob.payment.dto.response.OrderResponse;
import com.searchjob.payment.dto.response.PaymentStatisticsResponse;
import com.searchjob.payment.entity.OrderStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/orders")
@Tag(name = "Admin Payment & Order Management", description = "Endpoints dành cho Admin quản trị đơn hàng, lịch sử thanh toán toàn hệ thống và thống kê doanh thu")
@SecurityRequirement(name = "Bearer Authentication")
public class AdminOrderController {

    private final OrderUseCases orderService;

    public AdminOrderController(OrderUseCases orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    @Operation(summary = "Admin tra cứu lịch sử thanh toán / đơn hàng toàn hệ thống",
            description = "Lấy danh sách tất cả các đơn hàng, hỗ trợ lọc theo trạng thái, người dùng, cổng thanh toán và phân trang")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Danh sách đơn hàng thành công",
                    content = @Content(schema = @Schema(implementation = Page.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<Page<OrderResponse>> listAllOrders(
            @Parameter(description = "Lọc theo trạng thái đơn hàng: PENDING, PAID, CANCELLED, FAILED, EXPIRED")
            @RequestParam(value = "status", required = false) OrderStatus status,
            @Parameter(description = "Lọc theo ID người dùng / nhà tuyển dụng")
            @RequestParam(value = "userId", required = false) UUID userId,
            @Parameter(description = "Lọc theo cổng thanh toán: MOMO, ZALOPAY, VIETQR")
            @RequestParam(value = "provider", required = false) String provider,
            Pageable pageable) {
        return ResponseEntity.ok(orderService.getAllOrdersForAdmin(status, userId, provider, pageable));
    }

    @GetMapping("/statistics")
    @Operation(summary = "Admin xem báo cáo thống kê doanh thu và đơn hàng",
            description = "Tổng hợp tổng doanh thu từ các đơn PAID, số lượng đơn theo từng trạng thái và phân bổ doanh thu theo cổng thanh toán")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Thống kê doanh thu thành công",
                    content = @Content(schema = @Schema(implementation = PaymentStatisticsResponse.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<PaymentStatisticsResponse> getPaymentStatistics() {
        return ResponseEntity.ok(orderService.getPaymentStatistics());
    }
}
