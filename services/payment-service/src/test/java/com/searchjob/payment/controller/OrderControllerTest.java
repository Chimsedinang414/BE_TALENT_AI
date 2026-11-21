package com.searchjob.payment.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.payment.dto.request.CreateOrderRequest;
import com.searchjob.payment.dto.response.OrderResponse;
import com.searchjob.payment.dto.response.OrderStatusResponse;
import com.searchjob.payment.entity.ItemType;
import com.searchjob.payment.entity.OrderStatus;
import com.searchjob.payment.exception.GlobalExceptionHandler;
import com.searchjob.payment.gateway.PaymentGatewayRegistry;
import com.searchjob.payment.service.OrderService;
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

class OrderControllerTest {

    private MockMvc mockMvc;
    private StubOrderService orderService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        orderService = new StubOrderService();
        objectMapper = new ObjectMapper().findAndRegisterModules();
        OrderController controller = new OrderController(orderService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/orders creates order and returns 201 Created")
    void should_create_order_and_return_201() throws Exception {
        UUID userId = UUID.randomUUID();
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

        CreateOrderRequest request = new CreateOrderRequest(
                ItemType.SUBSCRIPTION,
                "plan-basic",
                BigDecimal.valueOf(499000),
                "Thanh toan goi Basic",
                "VIETQR",
                "http://localhost:3000/success",
                "http://localhost:3000/cancel"
        );

        mockMvc.perform(post("/api/v1/orders")
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").isNotEmpty())
                .andExpect(jsonPath("$.amount").value(499000))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.paymentProvider").value("VIETQR"))
                .andExpect(jsonPath("$.paymentUrl").value("https://img.vietqr.io/image/test.png"));
    }

    @Test
    @DisplayName("POST /api/v1/payments alias creates order and returns 201 Created")
    void should_create_order_via_payments_alias() throws Exception {
        UUID userId = UUID.randomUUID();
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

        CreateOrderRequest request = new CreateOrderRequest(
                ItemType.SUBSCRIPTION,
                "plan-basic",
                BigDecimal.valueOf(499000),
                "Thanh toan goi Basic",
                "VIETQR",
                "http://localhost:3000/success",
                "http://localhost:3000/cancel"
        );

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
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

        CreateOrderRequest request = new CreateOrderRequest(
                ItemType.SUBSCRIPTION,
                "plan-basic",
                BigDecimal.valueOf(499000),
                "Thanh toan goi Basic",
                "VIETQR",
                "http://localhost:3000/success",
                "http://localhost:3000/cancel"
        );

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
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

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
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    @DisplayName("GET /api/v1/orders/{id}/status returns lightweight order status for polling")
    void should_return_order_status() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

        mockMvc.perform(get("/api/v1/orders/" + orderId + "/status")
                        .principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.orderCode").value(123456L))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.paymentUrl").value("https://img.vietqr.io/image/test.png"));
    }

    @Test
    @DisplayName("GET /api/v1/payments/{id}/status alias returns order status")
    void should_return_order_status_via_payments_alias() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

        mockMvc.perform(get("/api/v1/payments/" + orderId + "/status")
                        .principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    @DisplayName("POST /api/v1/orders/{id}/cancel cancels order and returns 200 OK")
    void should_cancel_order() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel")
                        .principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("POST /api/v1/payments/{id}/cancel alias cancels order")
    void should_cancel_order_via_payments_alias() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

        mockMvc.perform(post("/api/v1/payments/" + orderId + "/cancel")
                        .principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("GET /api/v1/orders/my returns paginated orders")
    void should_get_my_orders_paginated() throws Exception {
        UUID userId = UUID.randomUUID();
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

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
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_RECRUITER"))
        );

        mockMvc.perform(get("/api/v1/payments/my")
                        .principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    // --- Stub ---
    private static class StubOrderService implements com.searchjob.payment.application.port.in.OrderUseCases {

        @Override
        public OrderResponse createOrder(UUID userId, CreateOrderRequest request, String idempotencyKey) {
            return createOrder(userId, request);
        }

        @Override
        public OrderResponse createOrder(UUID userId, CreateOrderRequest request) {
            return new OrderResponse(
                    UUID.randomUUID(),
                    123456L,
                    userId,
                    request.itemType(),
                    request.itemId(),
                    request.paymentMethod() != null ? request.paymentMethod() : "VIETQR",
                    request.amount(),
                    "VND",
                    request.description(),
                    OrderStatus.PENDING,
                    "https://img.vietqr.io/image/test.png",
                    "mock-qr",
                    Instant.now().plusSeconds(900),
                    Instant.now(),
                    Instant.now()
            );
        }

        @Override
        public OrderResponse getOrderById(UUID orderId, UUID currentUserId, boolean isAdmin) {
            return new OrderResponse(
                    orderId,
                    123456L,
                    currentUserId,
                    ItemType.SUBSCRIPTION,
                    "plan-basic",
                    "VIETQR",
                    BigDecimal.valueOf(499000),
                    "VND",
                    "Desc",
                    OrderStatus.PENDING,
                    "https://img.vietqr.io/image/test.png",
                    "mock-qr",
                    Instant.now().plusSeconds(900),
                    Instant.now(),
                    Instant.now()
            );
        }

        @Override
        public OrderStatusResponse getOrderStatus(UUID orderId, UUID currentUserId, boolean isAdmin) {
            return new OrderStatusResponse(
                    orderId,
                    123456L,
                    OrderStatus.PENDING,
                    "https://img.vietqr.io/image/test.png",
                    "mock-qr",
                    Instant.now().plusSeconds(900)
            );
        }

        @Override
        public OrderResponse cancelOrder(UUID orderId, UUID currentUserId, boolean isAdmin, String cancellationReason) {
            return new OrderResponse(
                    orderId,
                    123456L,
                    currentUserId,
                    ItemType.SUBSCRIPTION,
                    "plan-basic",
                    "VIETQR",
                    BigDecimal.valueOf(499000),
                    "VND",
                    "Desc",
                    OrderStatus.CANCELLED,
                    "https://img.vietqr.io/image/test.png",
                    "mock-qr",
                    Instant.now().plusSeconds(900),
                    Instant.now(),
                    Instant.now()
            );
        }

        @Override
        public Page<OrderResponse> getMyOrders(UUID userId, OrderStatus status, Pageable pageable) {
            OrderResponse item = new OrderResponse(
                    UUID.randomUUID(),
                    123456L,
                    userId,
                    ItemType.SUBSCRIPTION,
                    "plan-basic",
                    "VIETQR",
                    BigDecimal.valueOf(499000),
                    "VND",
                    "Desc",
                    status != null ? status : OrderStatus.PENDING,
                    "https://img.vietqr.io/image/test.png",
                    "mock-qr",
                    Instant.now().plusSeconds(900),
                    Instant.now(),
                    Instant.now()
            );
            return new PageImpl<>(List.of(item), pageable, 1);
        }

        @Override
        public List<OrderResponse> getMyOrders(UUID userId) {
            return List.of();
        }
    }
}
