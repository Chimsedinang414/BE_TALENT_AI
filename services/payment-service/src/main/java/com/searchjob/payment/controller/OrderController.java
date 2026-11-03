package com.searchjob.payment.controller;

import com.searchjob.payment.dto.request.CreateOrderRequest;
import com.searchjob.payment.dto.response.ErrorResponse;
import com.searchjob.payment.dto.response.OrderResponse;
import com.searchjob.payment.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Parameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Order & Payment", description = "Endpoints quản lý đơn hàng, hỗ trợ PayOS, MoMo và ZaloPay")
@SecurityRequirement(name = "Bearer Authentication")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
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
        OrderResponse response = orderService.createOrder(userId, request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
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
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        OrderResponse response = orderService.getOrderById(id, currentUserId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/my")
    @Operation(summary = "Lấy danh sách các đơn hàng của nhà tuyển dụng hiện tại")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Danh sách đơn hàng của người dùng",
                    content = @Content(schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ResponseEntity<List<OrderResponse>> getMyOrders(Authentication authentication) {
        UUID userId = (UUID) authentication.getPrincipal();
        List<OrderResponse> responses = orderService.getMyOrders(userId);
        return ResponseEntity.ok(responses);
    }
}
