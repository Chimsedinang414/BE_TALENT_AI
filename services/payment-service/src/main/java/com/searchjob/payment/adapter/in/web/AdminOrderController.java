package com.searchjob.payment.adapter.in.web;

import com.searchjob.payment.adapter.in.web.dto.request.CompleteManualRefundRequest;
import com.searchjob.payment.adapter.in.web.dto.request.RefundRequest;
import com.searchjob.payment.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.payment.adapter.in.web.dto.response.OrderResponse;
import com.searchjob.payment.adapter.in.web.dto.response.PaymentStatisticsResponse;
import com.searchjob.payment.adapter.in.web.dto.response.RefundResponse;
import com.searchjob.payment.adapter.in.web.mapper.PaymentWebMapper;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.RefundUseCases;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.RefundStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Inbound REST web adapter for administrative order inspection, statistics, and refunds. */
@RestController
@RequestMapping("/api/v1/admin/orders")
@Tag(name = "Admin Payment & Order Management", description = "Endpoints dành cho Admin quản trị đơn hàng, lịch sử thanh toán toàn hệ thống, hoàn tiền và thống kê doanh thu")
@SecurityRequirement(name = "Bearer Authentication")
public class AdminOrderController {

    private final OrderUseCases orderService;
    private final RefundUseCases refundService;
    private final PaymentWebMapper webMapper;

    @Autowired
    public AdminOrderController(OrderUseCases orderService,
                                @Autowired(required = false) RefundUseCases refundService,
                                PaymentWebMapper webMapper) {
        this.orderService = orderService;
        this.refundService = refundService;
        this.webMapper = webMapper != null ? webMapper : new PaymentWebMapper();
    }

    public AdminOrderController(OrderUseCases orderService, RefundUseCases refundService) {
        this(orderService, refundService, new PaymentWebMapper());
    }

    public AdminOrderController(OrderUseCases orderService) {
        this(orderService, null, new PaymentWebMapper());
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
            @Parameter(description = "Lọc theo trạng thái đơn hàng: PENDING, PAID, CANCELLED, FAILED, EXPIRED, REFUND_PENDING, REFUNDED")
            @RequestParam(value = "status", required = false) OrderStatus status,
            @Parameter(description = "Lọc theo ID người dùng / nhà tuyển dụng")
            @RequestParam(value = "userId", required = false) UUID userId,
            @Parameter(description = "Lọc theo cổng thanh toán: VNPAY, MOMO, ZALOPAY")
            @RequestParam(value = "provider", required = false) String provider,
            Pageable pageable) {
        PagedResult<Order> orders = orderService.getAllOrdersForAdmin(
                status, userId, provider, webMapper.toPageQuery(pageable));
        return ResponseEntity.ok(webMapper.toSpringPage(orders, pageable, webMapper::toOrderResponse));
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
        return ResponseEntity.ok(webMapper.toStatisticsResponse(orderService.getPaymentStatistics()));
    }

    @PostMapping("/{id}/refund")
    @Operation(summary = "Admin hoàn tiền cho đơn hàng đã thanh toán",
            description = "Gọi API hoàn tiền tới cổng thanh toán (VNPay/MoMo/ZaloPay) hoặc đưa đơn sang REFUND_PENDING để hoàn thủ công.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Xử lý yêu cầu hoàn tiền thành công",
                    content = @Content(schema = @Schema(implementation = RefundResponse.class))),
            @ApiResponse(responseCode = "400", description = "Trạng thái đơn hàng hoặc số tiền không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Không tìm thấy đơn hàng",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "Cổng thanh toán từ chối hoàn tiền",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<RefundResponse> refundOrder(
            @Parameter(description = "ID của đơn hàng cần hoàn tiền", required = true)
            @PathVariable("id") UUID orderId,
            @Valid @RequestBody RefundRequest request,
            Authentication authentication) {
        UUID adminId = extractActorId(authentication);
        Refund refund = requireRefundService().refundOrderByAdmin(webMapper.toCommand(orderId, adminId, request));
        return ResponseEntity.ok(webMapper.toRefundResponse(refund));
    }

    @PostMapping("/{id}/refund/complete-manual")
    @Operation(summary = "Admin xác nhận đã hoàn tiền thủ công cho đơn REFUND_PENDING",
            description = "Dùng cho các đơn hoàn tiền thủ công hoặc lỗi Saga Compensation sau khi kế toán chuyển khoản hoàn lại cho khách hàng.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Hoàn tất hoàn tiền thủ công",
                    content = @Content(schema = @Schema(implementation = RefundResponse.class))),
            @ApiResponse(responseCode = "400", description = "Đơn hàng không ở trạng thái REFUND_PENDING",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Không tìm thấy đơn hàng",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<RefundResponse> completeManualRefund(
            @Parameter(description = "ID của đơn hàng đang ở trạng thái REFUND_PENDING", required = true)
            @PathVariable("id") UUID orderId,
            @Valid @RequestBody CompleteManualRefundRequest request,
            Authentication authentication) {
        UUID adminId = extractActorId(authentication);
        Refund refund = requireRefundService().completeManualRefund(webMapper.toCommand(orderId, adminId, request));
        return ResponseEntity.ok(webMapper.toRefundResponse(refund));
    }

    @GetMapping("/{id}/refunds")
    @Operation(summary = "Admin xem lịch sử yêu cầu hoàn tiền của một đơn hàng")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Danh sách yêu cầu hoàn tiền của đơn hàng"),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Không tìm thấy đơn hàng",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<List<RefundResponse>> getOrderRefunds(
            @Parameter(description = "ID của đơn hàng", required = true)
            @PathVariable("id") UUID orderId) {
        List<RefundResponse> responses = requireRefundService().getOrderRefunds(orderId).stream()
                .map(webMapper::toRefundResponse)
                .toList();
        return ResponseEntity.ok(responses);
    }

    @GetMapping("/refunds")
    @Operation(summary = "Admin tra cứu danh sách các yêu cầu hoàn tiền (lọc theo trạng thái MANUAL_REQUIRED, COMPLETED, FAILED...)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Danh sách yêu cầu hoàn tiền phân trang",
                    content = @Content(schema = @Schema(implementation = Page.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<Page<RefundResponse>> listAllRefunds(
            @Parameter(description = "Lọc theo trạng thái hoàn tiền: PENDING, MANUAL_REQUIRED, PROCESSING, COMPLETED, FAILED")
            @RequestParam(value = "status", required = false) RefundStatus status,
            Pageable pageable) {
        PagedResult<Refund> refunds = requireRefundService().getRefundsForAdmin(status, webMapper.toPageQuery(pageable));
        return ResponseEntity.ok(webMapper.toSpringPage(refunds, pageable, webMapper::toRefundResponse));
    }

    private UUID extractActorId(Authentication authentication) {
        return authentication != null && authentication.getPrincipal() instanceof UUID id ? id : null;
    }

    private RefundUseCases requireRefundService() {
        if (refundService == null) {
            throw new IllegalStateException("Refund service is not configured");
        }
        return refundService;
    }
}
