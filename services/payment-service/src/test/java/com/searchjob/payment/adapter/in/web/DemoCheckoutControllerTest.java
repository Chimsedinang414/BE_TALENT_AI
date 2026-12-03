package com.searchjob.payment.adapter.in.web;

import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
import com.searchjob.payment.application.port.in.CreateOrderCommand;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.config.DemoCheckoutProperties;
import com.searchjob.payment.config.VietQrProperties;
import com.searchjob.payment.domain.model.ItemType;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DemoCheckoutControllerTest {

    private MockMvc mockMvc;
    private DemoCheckoutTokenHelper tokenHelper;
    private StubOrderUseCases orderUseCases;
    private RecordingWebhookUseCase webhookUseCase;
    private Order pendingOrder;

    @BeforeEach
    void setUp() {
        DemoCheckoutProperties demoProps = new DemoCheckoutProperties();
        demoProps.setEnabled(true);
        demoProps.setPublicBaseUrl("https://api.talentai.me");
        demoProps.setSigningSecret("demo-signing-secret-2026");

        tokenHelper = new DemoCheckoutTokenHelper(demoProps, new VietQrProperties(), "");

        pendingOrder = new Order(
                UUID.randomUUID(),
                1729482103948L,
                UUID.randomUUID(),
                ItemType.SUBSCRIPTION,
                "BASIC",
                new BigDecimal("499000.00"),
                "VND",
                "Thanh toan goi BASIC",
                OrderStatus.PENDING,
                "https://api.talentai.me/api/v1/webhooks/demo-checkout",
                "https://api.qrserver.com/qr",
                Instant.now().plus(15, ChronoUnit.MINUTES)
        );
        pendingOrder.setPaymentProvider("VIETQR");
        pendingOrder.setProviderOrderId("vietqr-1729482103948");

        orderUseCases = new StubOrderUseCases(pendingOrder);
        webhookUseCase = new RecordingWebhookUseCase();

        DemoCheckoutController controller = new DemoCheckoutController(
                orderUseCases, webhookUseCase, tokenHelper, createVietQrProperties());
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    private VietQrProperties createVietQrProperties() {
        VietQrProperties props = new VietQrProperties();
        props.setBankId("970422");
        props.setAccountNo("0798922674");
        props.setAccountName("NGUYENANHQUAN");
        return props;
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/demo-checkout renders VietQR portal with inline QR SVG and polling script")
    void should_render_checkout_page_when_signature_valid() throws Exception {
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"));

        mockMvc.perform(get("/api/v1/webhooks/demo-checkout")
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("1729482103948")))
                .andExpect(content().string(containsString("<svg")))
                .andExpect(content().string(containsString("napas")))
                .andExpect(content().string(containsString("/api/v1/webhooks/demo-checkout/portal.js")));
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/demo-checkout escapes XSS in description on MoMo portal and mobile scan page")
    void should_escape_xss_in_order_description() throws Exception {
        pendingOrder.setPaymentProvider("MOMO");
        pendingOrder.setDescription("<script>alert(1)</script>");
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"));

        mockMvc.perform(get("/api/v1/webhooks/demo-checkout")
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;script&gt;alert(1)&lt;/script&gt;")))
                .andExpect(content().string(not(containsString("<script>alert(1)</script>"))));

        mockMvc.perform(get("/api/v1/webhooks/demo-checkout/scan")
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;script&gt;alert(1)&lt;/script&gt;")))
                .andExpect(content().string(not(containsString("<script"))));
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/demo-checkout returns 403 when signature is invalid")
    void should_reject_render_when_signature_invalid() throws Exception {
        mockMvc.perform(get("/api/v1/webhooks/demo-checkout")
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("sig", "tampered-signature"))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("không hợp lệ")));
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/demo-checkout/confirm processes PAID notification")
    void should_confirm_paid_notification_when_valid() throws Exception {
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"));

        mockMvc.perform(post("/api/v1/webhooks/demo-checkout/confirm")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("sig", sig)
                        .param("action", "PAID"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Thanh toán thành công")));

        assertThat(webhookUseCase.lastProvider).isEqualTo("VIETQR");
        assertThat(webhookUseCase.lastNotification).isNotNull();
        assertThat(webhookUseCase.lastNotification.successful()).isTrue();
        assertThat(webhookUseCase.lastNotification.orderCode()).isEqualTo(1729482103948L);
        assertThat(webhookUseCase.lastNotification.amount()).isEqualByComparingTo("499000.00");
        assertThat(webhookUseCase.lastNotification.providerTransactionId()).isEqualTo("TXN-PAID-1729482103948");
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/demo-checkout/confirm processes FAILED notification")
    void should_confirm_failed_notification_when_action_failed() throws Exception {
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"));

        mockMvc.perform(post("/api/v1/webhooks/demo-checkout/confirm")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("sig", sig)
                        .param("action", "FAILED"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Đã hủy giao dịch")));

        assertThat(webhookUseCase.lastNotification).isNotNull();
        assertThat(webhookUseCase.lastNotification.successful()).isFalse();
        assertThat(webhookUseCase.lastNotification.providerTransactionId()).isEqualTo("TXN-FAILED-1729482103948");
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/demo-checkout/confirm returns 403 and ignores tampered request")
    void should_reject_confirm_when_signature_invalid() throws Exception {
        mockMvc.perform(post("/api/v1/webhooks/demo-checkout/confirm")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("sig", "bad-sig")
                        .param("action", "PAID"))
                .andExpect(status().isForbidden());

        assertThat(webhookUseCase.lastNotification).isNull();
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/demo-checkout renders MoMo-branded QR portal with countdown and status URL")
    void should_render_momo_checkout_page_with_redirect_inputs() throws Exception {
        pendingOrder.setPaymentProvider("MOMO");
        String returnUrl = "https://talentai.me/recruiter/billing/success";
        String cancelUrl = "https://talentai.me/recruiter/billing/cancel";
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"), returnUrl, cancelUrl);

        mockMvc.perform(get("/api/v1/webhooks/demo-checkout")
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("returnUrl", returnUrl)
                        .param("cancelUrl", cancelUrl)
                        .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Quét mã để thanh toán")))
                .andExpect(content().string(containsString("#ae2070")))
                .andExpect(content().string(containsString("<svg")))
                .andExpect(content().string(containsString("data-status-url=")))
                .andExpect(content().string(containsString("Đang chờ bạn quét ...")))
                .andExpect(content().string(not(containsString("DEMO"))))
                .andExpect(content().string(not(containsString("giả lập"))));
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/demo-checkout/scan renders mobile confirm page with Thanh toán / Hủy")
    void should_render_mobile_scan_page_for_momo_and_vietqr() throws Exception {
        pendingOrder.setPaymentProvider("MOMO");
        String returnUrl = "https://talentai.me/recruiter/billing/success";
        String cancelUrl = "https://talentai.me/recruiter/billing/cancel";
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"), returnUrl, cancelUrl);

        mockMvc.perform(get("/api/v1/webhooks/demo-checkout/scan")
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("returnUrl", returnUrl)
                        .param("cancelUrl", cancelUrl)
                        .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ví MoMo")))
                .andExpect(content().string(containsString("Thanh toán")))
                .andExpect(content().string(containsString("Hủy")))
                .andExpect(content().string(containsString("name=\"returnUrl\"")))
                .andExpect(content().string(not(containsString("<script"))));
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/demo-checkout renders VietQR bank details when provider is VIETQR")
    void should_render_vietqr_bank_details() throws Exception {
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"));

        mockMvc.perform(get("/api/v1/webhooks/demo-checkout")
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("VietQR")))
                .andExpect(content().string(containsString("0798922674")))
                .andExpect(content().string(containsString("NGUYENANHQUAN")))
                .andExpect(content().string(containsString("<svg")));
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/demo-checkout/status returns PAID and FE callback redirectUrl after payment")
    void should_return_paid_status_and_callback_redirect_url() throws Exception {
        pendingOrder.setPaymentProvider("MOMO");
        String returnUrl = "https://talentai.me/recruiter/billing/success";
        String cancelUrl = "https://talentai.me/recruiter/billing/cancel";
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"), returnUrl, cancelUrl);

        mockMvc.perform(get("/api/v1/webhooks/demo-checkout/status")
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("returnUrl", returnUrl)
                        .param("cancelUrl", cancelUrl)
                        .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.redirectUrl").value(""));

        pendingOrder.markPaid();

        mockMvc.perform(get("/api/v1/webhooks/demo-checkout/status")
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("returnUrl", returnUrl)
                        .param("cancelUrl", cancelUrl)
                        .param("sig", sig))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.redirectUrl").value(
                        "https://talentai.me/recruiter/billing/success?orderCode=1729482103948&provider=MOMO&status=PAID"));
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/demo-checkout/portal.js serves polling script")
    void should_serve_portal_polling_script() throws Exception {
        mockMvc.perform(get("/api/v1/webhooks/demo-checkout/portal.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("pollStatus")));
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/demo-checkout/confirm renders callback redirect for signed MoMo returnUrl")
    void should_confirm_momo_paid_and_render_callback_redirect() throws Exception {
        pendingOrder.setPaymentProvider("MOMO");
        pendingOrder.setProviderOrderId("momo-demo-1729482103948");
        String returnUrl = "https://talentai.me/recruiter/billing/success";
        String cancelUrl = "https://talentai.me/recruiter/billing/cancel";
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"), returnUrl, cancelUrl);

        mockMvc.perform(post("/api/v1/webhooks/demo-checkout/confirm")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("returnUrl", returnUrl)
                        .param("cancelUrl", cancelUrl)
                        .param("sig", sig)
                        .param("action", "PAID"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Thanh toán thành công")))
                .andExpect(content().string(containsString("Quay về TalentAI ngay")))
                .andExpect(content().string(containsString("https://talentai.me/recruiter/billing/success?orderCode=1729482103948&amp;provider=MOMO&amp;status=PAID")));

        assertThat(webhookUseCase.lastProvider).isEqualTo("MOMO");
        assertThat(webhookUseCase.lastNotification.successful()).isTrue();
    }

    @Test
    @DisplayName("GET /api/v1/webhooks/demo-checkout rejects tampered returnUrl with 403")
    void should_reject_tampered_return_url() throws Exception {
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"),
                "https://talentai.me/success", "https://talentai.me/cancel");

        mockMvc.perform(get("/api/v1/webhooks/demo-checkout")
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("returnUrl", "https://evil.example/phish")
                        .param("cancelUrl", "https://talentai.me/cancel")
                        .param("sig", sig))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/demo-checkout/confirm is idempotent when order already PAID")
    void should_be_idempotent_when_order_already_paid() throws Exception {
        pendingOrder.markPaid();
        String sig = tokenHelper.sign(pendingOrder.getOrderCode(), new BigDecimal("499000"));

        mockMvc.perform(post("/api/v1/webhooks/demo-checkout/confirm")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("orderCode", String.valueOf(pendingOrder.getOrderCode()))
                        .param("amount", "499000")
                        .param("sig", sig)
                        .param("action", "PAID"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("đã được xác nhận thanh toán trước đó")));

        assertThat(webhookUseCase.lastNotification).isNull();
    }

    private static final class StubOrderUseCases implements OrderUseCases {
        private final Order order;

        private StubOrderUseCases(Order order) {
            this.order = order;
        }

        @Override
        public Optional<Order> findOrderByOrderCode(Long orderCode) {
            return order != null && order.getOrderCode().equals(orderCode) ? Optional.of(order) : Optional.empty();
        }

        @Override
        public Order createOrder(CreateOrderCommand command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Order getOrderById(UUID orderId, UUID currentUserId, boolean isAdmin) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Order getOrderStatus(UUID orderId, UUID currentUserId, boolean isAdmin) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Order cancelOrder(UUID orderId, UUID currentUserId, boolean isAdmin, String cancellationReason) {
            throw new UnsupportedOperationException();
        }

        @Override
        public PagedResult<Order> getMyOrders(UUID userId, OrderStatus status, PageQuery pageQuery) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Order> getMyOrders(UUID userId) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class RecordingWebhookUseCase implements PaymentWebhookUseCase {
        String lastProvider;
        PaymentWebhookNotification lastNotification;

        @Override
        public void processVietQrWebhook(String rawPayload, String headersJson, String ipAddress) {
        }

        @Override
        public void processWebhook(String provider, String rawPayload, String headersJson, String ipAddress) {
        }

        @Override
        public void processTrustedNotification(String provider, PaymentWebhookNotification notification, String rawPayload) {
            this.lastProvider = provider;
            this.lastNotification = notification;
        }
    }
}
