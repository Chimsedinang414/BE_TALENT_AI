package com.searchjob.payment.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.adapter.in.web.dto.request.CreateOrderRequest;
import com.searchjob.payment.adapter.in.web.exception.GlobalExceptionHandler;
import com.searchjob.payment.application.port.in.CreateOrderCommand;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.domain.model.ItemType;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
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

class OrderControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        OrderController controller = new OrderController(new StubOrderUseCases());
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/orders creates order and returns 201 Created")
    void should_create_order_and_return_201() throws Exception {
        UUID userId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        CreateOrderRequest request = new CreateOrderRequest(
                ItemType.SUBSCRIPTION, "plan-basic", BigDecimal.valueOf(499000),
                "Thanh toan goi Basic", "VNPAY",
                "http://localhost:3000/success", "http://localhost:3000/cancel");

        mockMvc.perform(post("/api/v1/orders")
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").isNotEmpty())
                .andExpect(jsonPath("$.amount").value(499000))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.paymentProvider").value("VNPAY"))
                .andExpect(jsonPath("$.paymentUrl").value("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?vnp_TxnRef=123456"));
    }

    @Test
    @DisplayName("POST /api/v1/orders accepts legacy VIETQR alias mapped to VNPAY")
    void should_create_order_with_legacy_vietqr_alias() throws Exception {
        UUID userId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));
        CreateOrderRequest request = new CreateOrderRequest(
                ItemType.SUBSCRIPTION, "plan-basic", BigDecimal.valueOf(499000),
                "Thanh toan goi Basic", "VIETQR",
                "http://localhost:3000/success", "http://localhost:3000/cancel");

        mockMvc.perform(post("/api/v1/orders")
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentProvider").value("VNPAY"))
                .andExpect(jsonPath("$.paymentUrl").value("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?vnp_TxnRef=123456"));
    }

    @Test
    @DisplayName("POST /api/v1/payments alias creates order and returns 201 Created")
    void should_create_order_via_payments_alias() throws Exception {
        UUID userId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        CreateOrderRequest request = new CreateOrderRequest(
                ItemType.SUBSCRIPTION, "plan-basic", BigDecimal.valueOf(499000),
                "Thanh toan goi Basic", "VIETQR",
                "http://localhost:3000/success", "http://localhost:3000/cancel");

        mockMvc.perform(post("/api/v1/payments")
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").isNotEmpty())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    @DisplayName("POST /api/v1/orders accepts Idempotency-Key header")
    void should_accept_idempotency_key_header() throws Exception {
        UUID userId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        CreateOrderRequest request = new CreateOrderRequest(
                ItemType.SUBSCRIPTION, "plan-basic", BigDecimal.valueOf(499000),
                "Thanh toan goi Basic", "VIETQR",
                "http://localhost:3000/success", "http://localhost:3000/cancel");

        mockMvc.perform(post("/api/v1/orders")
                        .header("Idempotency-Key", "test-key-12345")
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").isNotEmpty());
    }

    @Test
    @DisplayName("POST /api/v1/orders returns 400 VALIDATION_FAILED when fields are invalid")
    void should_return_400_when_validation_fails() throws Exception {
        UUID userId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        String invalidBody = """
                {
                    "itemType": null,
                    "itemId": "",
                    "amount": -1000,
                    "returnUrl": "",
                    "cancelUrl": ""
                }
                """;

        mockMvc.perform(post("/api/v1/orders")
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fieldErrors").isArray());
    }

    @Test
    @DisplayName("GET /api/v1/orders/{id} returns 200 OK with order details")
    void should_return_order_by_id() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        mockMvc.perform(get("/api/v1/orders/" + orderId).principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    @DisplayName("GET /api/v1/orders/{id}/status returns lightweight order status for polling")
    void should_return_order_status() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        mockMvc.perform(get("/api/v1/orders/" + orderId + "/status").principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.orderCode").value(123456L))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.paymentUrl").value("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?vnp_TxnRef=123456"));
    }

    @Test
    @DisplayName("GET /api/v1/payments/{id}/status alias returns order status")
    void should_return_order_status_via_payments_alias() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        mockMvc.perform(get("/api/v1/payments/" + orderId + "/status").principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    @DisplayName("POST /api/v1/orders/{id}/cancel cancels order and returns 200 OK")
    void should_cancel_order() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel").principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("POST /api/v1/payments/{id}/cancel alias cancels order")
    void should_cancel_order_via_payments_alias() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        mockMvc.perform(post("/api/v1/payments/" + orderId + "/cancel").principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("GET /api/v1/orders/my returns paginated orders")
    void should_get_my_orders_paginated() throws Exception {
        UUID userId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        mockMvc.perform(get("/api/v1/orders/my")
                        .param("status", "PENDING")
                        .param("page", "0")
                        .param("size", "10")
                        .principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("GET /api/v1/payments/my alias returns paginated orders")
    void should_get_my_orders_via_payments_alias() throws Exception {
        UUID userId = UUID.randomUUID();
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER")));

        mockMvc.perform(get("/api/v1/payments/my").principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    private static class StubOrderUseCases implements OrderUseCases {
        @Override
        public Order createOrder(CreateOrderCommand command) {
            Order order = sampleOrder(UUID.randomUUID(), command.userId(), OrderStatus.PENDING);
            order.setItemType(command.itemType());
            order.setItemId(command.itemId());
            String requestedProvider = command.paymentMethod() != null ? command.paymentMethod().trim().toUpperCase() : "VNPAY";
            order.setPaymentProvider("VIETQR".equals(requestedProvider) ? "VNPAY" : requestedProvider);
            order.setAmount(command.amount());
            order.setDescription(command.description());
            return order;
        }

        @Override
        public Order getOrderById(UUID orderId, UUID currentUserId, boolean isAdmin) {
            return sampleOrder(orderId, currentUserId, OrderStatus.PENDING);
        }

        @Override
        public Order getOrderStatus(UUID orderId, UUID currentUserId, boolean isAdmin) {
            return sampleOrder(orderId, currentUserId, OrderStatus.PENDING);
        }

        @Override
        public Order cancelOrder(UUID orderId, UUID currentUserId, boolean isAdmin, String cancellationReason) {
            return sampleOrder(orderId, currentUserId, OrderStatus.CANCELLED);
        }

        @Override
        public PagedResult<Order> getMyOrders(UUID userId, OrderStatus status, PageQuery pageQuery) {
            Order item = sampleOrder(UUID.randomUUID(), userId, status != null ? status : OrderStatus.PENDING);
            return new PagedResult<>(List.of(item), pageQuery.page(), pageQuery.size(), 1L, 1);
        }

        @Override
        public List<Order> getMyOrders(UUID userId) {
            return List.of();
        }

        private Order sampleOrder(UUID orderId, UUID userId, OrderStatus status) {
            Order order = new Order(
                    orderId, 123456L, userId, ItemType.SUBSCRIPTION, "plan-basic",
                    BigDecimal.valueOf(499000), "VND", "Desc", status,
                    "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?vnp_TxnRef=123456", "", Instant.now().plusSeconds(900));
            order.setPaymentProvider("VNPAY");
            order.setCreatedAt(Instant.now());
            order.setUpdatedAt(Instant.now());
            return order;
        }
    }
}
