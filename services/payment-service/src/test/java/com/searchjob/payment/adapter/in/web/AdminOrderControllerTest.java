package com.searchjob.payment.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.in.web.dto.request.CompleteManualRefundRequest;
import com.searchjob.payment.adapter.in.web.dto.request.RefundRequest;
import com.searchjob.payment.adapter.in.web.exception.GlobalExceptionHandler;
import com.searchjob.payment.application.port.in.CompleteManualRefundCommand;
import com.searchjob.payment.application.port.in.CreateOrderCommand;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.RefundOrderCommand;
import com.searchjob.payment.application.port.in.RefundUseCases;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.RefundSource;
import com.searchjob.payment.domain.model.RefundStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
        @Override public Order createOrder(CreateOrderCommand command) { return null; }
        @Override public Order getOrderById(UUID orderId, UUID currentUserId, boolean isAdmin) { return null; }
        @Override public Order getOrderStatus(UUID orderId, UUID currentUserId, boolean isAdmin) { return null; }
        @Override public Order cancelOrder(UUID orderId, UUID currentUserId, boolean isAdmin, String cancellationReason) { return null; }
        @Override public PagedResult<Order> getMyOrders(UUID userId, OrderStatus status, PageQuery pageQuery) { return PagedResult.empty(pageQuery); }
        @Override public List<Order> getMyOrders(UUID userId) { return List.of(); }
    }

    private static class StubRefundUseCases implements RefundUseCases {
        @Override
        public Refund refundOrderByAdmin(RefundOrderCommand command) {
            return sample(command.orderId(), command.adminId(), "GW-REF-1", RefundStatus.COMPLETED, command.reason());
        }

        @Override
        public Refund completeManualRefund(CompleteManualRefundCommand command) {
            return sample(command.orderId(), command.adminId(), command.providerRefundId(), RefundStatus.COMPLETED, "Manual");
        }

        @Override
        public void compensateFailedSubscription(UUID orderId, Long orderCode, String reason) {
        }

        @Override
        public List<Refund> getOrderRefunds(UUID orderId) {
            return List.of(sample(orderId, null, null, RefundStatus.MANUAL_REQUIRED, "Saga"));
        }

        @Override
        public PagedResult<Refund> getRefundsForAdmin(RefundStatus status, PageQuery pageQuery) {
            Refund item = sample(UUID.randomUUID(), null, null,
                    status != null ? status : RefundStatus.MANUAL_REQUIRED, "Pending");
            return new PagedResult<>(List.of(item), pageQuery.page(), pageQuery.size(), 1L, 1);
        }

        private Refund sample(UUID orderId, UUID adminId, String refId, RefundStatus status, String reason) {
            Refund r = new Refund();
            r.setId(UUID.randomUUID());
            r.setOrderId(orderId);
            r.setOrderCode(123456L);
            r.setUserId(UUID.randomUUID());
            r.setInitiatedBy(adminId);
            r.setAmount(BigDecimal.valueOf(499000));
            r.setCurrency("VND");
            r.setProvider("MOMO");
            r.setProviderRefundId(refId);
            r.setReason(reason);
            r.setSource(RefundSource.ADMIN_API);
            r.setStatus(status);
            r.setCreatedAt(Instant.now());
            r.setUpdatedAt(Instant.now());
            return r;
        }
    }
}
