package com.searchjob.payment.adapter.in.web;

import com.searchjob.payment.adapter.in.web.dto.request.CreateOrderRequest;
import com.searchjob.payment.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.payment.adapter.in.web.dto.response.MobileOrderResponse;
import com.searchjob.payment.adapter.in.web.dto.response.OrderResponse;
import com.searchjob.payment.adapter.in.web.dto.response.OrderStatusResponse;
import com.searchjob.payment.adapter.in.web.dto.response.TransactionResponse;
import com.searchjob.payment.adapter.in.web.mapper.PaymentWebMapper;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.exception.InvalidOrderStateException;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Inbound REST web adapter for recruiter/admin payment order management. */
@RestController
@RequestMapping({"/api/v1/orders", "/api/v1/payments"})
@Tag(name = "Order & Payment", description = "Endpoints quản lý đơn hàng, hỗ trợ VietQR, MoMo và ZaloPay")
@SecurityRequirement(name = "Bearer Authentication")
public class OrderController {

    private final OrderUseCases orderService;
    private final PaymentWebMapper webMapper;

    @Autowired
    public OrderController(OrderUseCases orderService, PaymentWebMapper webMapper) {
        this.orderService = orderService;
        this.webMapper = webMapper != null ? webMapper : new PaymentWebMapper();
    }

    public OrderController(OrderUseCases orderService) {
        this(orderService, new PaymentWebMapper());
    }

    @PostMapping
    @Operation(summary = "Tạo đơn hàng thanh toán gói dịch vụ hoặc mua lẻ",
            description = "Tạo đơn hàng mới. Hỗ trợ Idempotency-Key để chống double-click / gửi trùng lặp yêu cầu.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Đơn hàng tạo thành công, trả về link thanh toán và mã QR nếu cổng hỗ trợ",
                    content = @Content(schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "Dữ liệu đầu vào không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_RECRUITER hoặc ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<OrderResponse> createOrder(
            @Parameter(description = "Idempotency key duy nhất cho mỗi giao dịch (UUID) để chống duplicate request")
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request,
            Authentication authentication) {
        UUID userId = (UUID) authentication.getPrincipal();
        String userEmail = authentication.getDetails() instanceof String s ? s : null;
        Order order = orderService.createOrder(webMapper.toCommand(userId, userEmail, request, idempotencyKey));
        return ResponseEntity.status(HttpStatus.CREATED).body(webMapper.toOrderResponse(order));
    }

    @PostMapping("/mobile")
    @Operation(summary = "Tạo order với dữ liệu khởi chạy thanh toán mobile",
            description = "Dành cho mobile client. ZaloPay trả zp_trans_token cho ZPDK; paymentUrl là fallback. "
                    + "Luồng POST /api/v1/orders hiện có cho web không thay đổi.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Order và hướng thanh toán mobile được tạo",
                    content = @Content(schema = @Schema(implementation = MobileOrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "Dữ liệu đầu vào hoặc Idempotency-Key không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_RECRUITER hoặc ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<MobileOrderResponse> createMobileOrder(
            @Parameter(required = true,
                    description = "UUID duy nhất cho lần mua này; dùng lại nếu retry cùng request")
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request,
            Authentication authentication) {
        UUID userId = (UUID) authentication.getPrincipal();
        String userEmail = authentication.getDetails() instanceof String s ? s : null;
        String validatedIdempotencyKey = validateMobileIdempotencyKey(idempotencyKey);
        Order order = orderService.createOrder(
                webMapper.toMobileCommand(userId, userEmail, request, validatedIdempotencyKey));
        return ResponseEntity.status(HttpStatus.CREATED).body(MobileOrderResponse.from(order));
    }

    private String validateMobileIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new InvalidOrderStateException("Idempotency-Key is required for mobile checkout");
        }
        String normalizedKey = idempotencyKey.trim();
        try {
            UUID.fromString(normalizedKey);
        } catch (IllegalArgumentException exception) {
            throw new InvalidOrderStateException("Idempotency-Key must be a UUID");
        }
        return normalizedKey;
    }

    @GetMapping("/{id}")
    @Operation(summary = "Lấy thông tin và trạng thái đơn hàng theo ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Chi tiết đơn hàng",
                    content = @Content(schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Không có quyền xem đơn hàng của người khác",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Không tìm thấy đơn hàng",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<OrderResponse> getOrderById(@PathVariable("id") UUID id,
                                                      Authentication authentication) {
        UUID currentUserId = (UUID) authentication.getPrincipal();
        boolean isAdmin = hasAdminAuthority(authentication);
        Order order = orderService.getOrderById(id, currentUserId, isAdmin);
        return ResponseEntity.ok(webMapper.toOrderResponse(order));
    }

    @GetMapping("/{id}/status")
    @Operation(summary = "Lấy trạng thái đơn hàng rút gọn phục vụ polling")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Trạng thái đơn hàng",
                    content = @Content(schema = @Schema(implementation = OrderStatusResponse.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Không có quyền xem đơn hàng của người khác",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Không tìm thấy đơn hàng",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<OrderStatusResponse> getOrderStatus(@PathVariable("id") UUID id,
                                                              Authentication authentication) {
        UUID currentUserId = (UUID) authentication.getPrincipal();
        boolean isAdmin = hasAdminAuthority(authentication);
        Order order = orderService.getOrderStatus(id, currentUserId, isAdmin);
        return ResponseEntity.ok(webMapper.toOrderStatusResponse(order));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Hủy đơn hàng đang chờ thanh toán")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Đơn hàng đã được hủy",
                    content = @Content(schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "Đơn hàng không ở trạng thái PENDING để hủy",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Không có quyền hủy đơn hàng của người khác",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Không tìm thấy đơn hàng",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<OrderResponse> cancelOrder(@PathVariable("id") UUID id,
                                                     Authentication authentication) {
        UUID currentUserId = (UUID) authentication.getPrincipal();
        boolean isAdmin = hasAdminAuthority(authentication);
        Order order = orderService.cancelOrder(id, currentUserId, isAdmin, "User requested cancellation");
        return ResponseEntity.ok(webMapper.toOrderResponse(order));
    }

    @GetMapping("/my")
    @Operation(summary = "Lấy danh sách các đơn hàng của nhà tuyển dụng hiện tại",
            description = "Hỗ trợ phân trang và lọc theo trạng thái đơn hàng (PENDING, PAID, CANCELLED, ...)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Danh sách đơn hàng của người dùng",
                    content = @Content(schema = @Schema(implementation = Page.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<Page<OrderResponse>> getMyOrders(
            @RequestParam(value = "status", required = false) OrderStatus status,
            Pageable pageable,
            Authentication authentication) {
        UUID userId = (UUID) authentication.getPrincipal();
        PagedResult<Order> result = orderService.getMyOrders(userId, status, webMapper.toPageQuery(pageable));
        return ResponseEntity.ok(webMapper.toSpringPage(result, pageable, webMapper::toOrderResponse));
    }

    @GetMapping("/{id}/transactions")
    @Operation(summary = "Xem lịch sử các giao dịch cổng thanh toán của một đơn hàng",
            description = "Trả về chi tiết các giao dịch qua cổng MoMo, ZaloPay hoặc VietQR gắn với đơn hàng")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Danh sách giao dịch"),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Không có quyền xem đơn hàng của người khác",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Không tìm thấy đơn hàng",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<List<TransactionResponse>> getOrderTransactions(
            @PathVariable("id") UUID id,
            Authentication authentication) {
        UUID currentUserId = (UUID) authentication.getPrincipal();
        boolean isAdmin = hasAdminAuthority(authentication);
        List<TransactionResponse> responses = orderService.getOrderTransactions(id, currentUserId, isAdmin).stream()
                .map(webMapper::toTransactionResponse)
                .toList();
        return ResponseEntity.ok(responses);
    }

    private boolean hasAdminAuthority(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
