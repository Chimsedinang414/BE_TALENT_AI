package com.searchjob.payment.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.RefundUseCases;
import com.searchjob.payment.dto.request.CompleteManualRefundRequest;
import com.searchjob.payment.dto.request.CreateOrderRequest;
import com.searchjob.payment.dto.request.RefundRequest;
import com.searchjob.payment.dto.response.OrderResponse;
import com.searchjob.payment.dto.response.OrderStatusResponse;
import com.searchjob.payment.dto.response.RefundResponse;
import com.searchjob.payment.entity.OrderStatus;
import com.searchjob.payment.entity.RefundSource;
import com.searchjob.payment.entity.RefundStatus;
import com.searchjob.payment.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminOrderControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        AdminOrderController controller = new AdminOrderController(new StubOrderUseCases(), new StubRefundUseCases());
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/admin/orders/{id}/refund processes refund and returns 200")
    void should_refund_order_by_admin() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                adminId, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        mockMvc.perform(post("/api/v1/admin/orders/" + orderId + "/refund")
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(null, "Hoàn tiền cho khách"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.source").value("ADMIN_API"));
    }

    @Test
    @DisplayName("POST /api/v1/admin/orders/{id}/refund/complete-manual confirms manual refund")
    void should_complete_manual_refund() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                adminId, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        mockMvc.perform(post("/api/v1/admin/orders/" + orderId + "/refund/complete-manual")
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CompleteManualRefundRequest("FT123456", "Done"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.providerRefundId").value("FT123456"))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    @DisplayName("GET /api/v1/admin/orders/refunds and /{id}/refunds return refund records")
    void should_list_refunds_for_admin() throws Exception {
        UUID orderId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/admin/orders/refunds").param("status", "MANUAL_REQUIRED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("MANUAL_REQUIRED"));

        mockMvc.perform(get("/api/v1/admin/orders/" + orderId + "/refunds"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderId").value(orderId.toString()));
    }

    private static class StubOrderUseCases implements OrderUseCases {
        @Override public OrderResponse createOrder(UUID userId, CreateOrderRequest request) { return null; }
        @Override public OrderResponse createOrder(UUID userId, CreateOrderRequest request, String idempotencyKey) { return null; }
        @Override public OrderResponse getOrderById(UUID orderId, UUID currentUserId, boolean isAdmin) { return null; }
        @Override public OrderStatusResponse getOrderStatus(UUID orderId, UUID currentUserId, boolean isAdmin) { return null; }
        @Override public OrderResponse cancelOrder(UUID orderId, UUID currentUserId, boolean isAdmin, String cancellationReason) { return null; }
        @Override public Page<OrderResponse> getMyOrders(UUID userId, OrderStatus status, Pageable pageable) { return Page.empty(); }
        @Override public List<OrderResponse> getMyOrders(UUID userId) { return List.of(); }
    }

    private static class StubRefundUseCases implements RefundUseCases {
        @Override
        public RefundResponse refundOrderByAdmin(UUID orderId, UUID adminId, RefundRequest request) {
            return sample(orderId, adminId, "GW-REF-1", RefundStatus.COMPLETED, request.reason());
        }

        @Override
        public RefundResponse completeManualRefund(UUID orderId, UUID adminId, CompleteManualRefundRequest request) {
            return sample(orderId, adminId, request.providerRefundId(), RefundStatus.COMPLETED, "Manual");
        }

        @Override
        public void compensateFailedSubscription(UUID orderId, Long orderCode, String reason) {
        }

        @Override
        public List<RefundResponse> getOrderRefunds(UUID orderId) {
            return List.of(sample(orderId, null, null, RefundStatus.MANUAL_REQUIRED, "Saga"));
        }

        @Override
        public Page<RefundResponse> getRefundsForAdmin(RefundStatus status, Pageable pageable) {
            return new PageImpl<>(List.of(sample(UUID.randomUUID(), null, null,
                    status != null ? status : RefundStatus.MANUAL_REQUIRED, "Pending")), pageable, 1);
        }

        private RefundResponse sample(UUID orderId, UUID adminId, String refId, RefundStatus status, String reason) {
            return new RefundResponse(
                    UUID.randomUUID(), orderId, 123456L, UUID.randomUUID(), adminId,
                    BigDecimal.valueOf(499000), "VND", "MOMO", refId, reason,
                    RefundSource.ADMIN_API, status, Instant.now(), Instant.now()
            );
        }
    }
}
