package com.searchjob.payment.adapter.in.web;

import com.searchjob.payment.adapter.in.web.DemoCheckoutHtmlRenderer.ResultPageModel;
import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.config.VietQrProperties;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

/**
 * Opt-in HTML demo checkout controller allowing QR scans on mobile devices to simulate
 * payment success or failure without external bank or wallet providers.
 */
@Hidden
@RestController
@RequestMapping("/api/v1/webhooks/demo-checkout")
@Profile("!prod")
@ConditionalOnProperty(name = "payment.demo-checkout.enabled", havingValue = "true")
public class DemoCheckoutController {

    private static final MediaType HTML_UTF8 = new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8);

    private final OrderUseCases orderUseCases;
    private final PaymentWebhookUseCase paymentWebhookUseCase;
    private final DemoCheckoutTokenHelper tokenHelper;
    private final VietQrProperties vietQrProperties;

    public DemoCheckoutController(
            OrderUseCases orderUseCases,
            PaymentWebhookUseCase paymentWebhookUseCase,
            DemoCheckoutTokenHelper tokenHelper) {
        this(orderUseCases, paymentWebhookUseCase, tokenHelper, null);
    }

    @Autowired
    public DemoCheckoutController(
            OrderUseCases orderUseCases,
            PaymentWebhookUseCase paymentWebhookUseCase,
            DemoCheckoutTokenHelper tokenHelper,
            @Autowired(required = false) VietQrProperties vietQrProperties) {
        this.orderUseCases = orderUseCases;
        this.paymentWebhookUseCase = paymentWebhookUseCase;
        this.tokenHelper = tokenHelper;
        this.vietQrProperties = vietQrProperties;
    }

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> renderCheckoutPage(
            @RequestParam("orderCode") Long orderCode,
            @RequestParam("amount") BigDecimal amount,
            @RequestParam("sig") String sig,
            @RequestParam(value = "returnUrl", required = false) String returnUrl,
            @RequestParam(value = "cancelUrl", required = false) String cancelUrl) {
        if (!tokenHelper.verify(orderCode, amount, returnUrl, cancelUrl, sig)) {
            return renderError(HttpStatus.FORBIDDEN, null,
                    "Liên kết không hợp lệ", "Chữ ký xác thực đơn hàng không hợp lệ hoặc đã bị thay đổi.");
        }

        Optional<Order> maybeOrder = orderUseCases.findOrderByOrderCode(orderCode);
        if (maybeOrder.isEmpty()) {
            return renderError(HttpStatus.NOT_FOUND, null,
                    "Không tìm thấy đơn hàng", "Mã đơn hàng không tồn tại trong hệ thống.");
        }

        Order order = maybeOrder.get();
        if (order.getAmount().compareTo(amount) != 0) {
            return renderError(HttpStatus.FORBIDDEN, order.getPaymentProvider(),
                    "Sai lệch số tiền", "Số tiền trên liên kết không khớp với giá trị đơn hàng.");
        }

        return htmlResponse(HttpStatus.OK, DemoCheckoutHtmlRenderer.renderOrderActionPage(
                order, sig, returnUrl, cancelUrl, vietQrProperties));
    }

    @PostMapping(value = "/confirm", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> confirmDemoPayment(
            @RequestParam("orderCode") Long orderCode,
            @RequestParam("amount") BigDecimal amount,
            @RequestParam("sig") String sig,
            @RequestParam(value = "action", defaultValue = "PAID") String action,
            @RequestParam(value = "returnUrl", required = false) String returnUrl,
            @RequestParam(value = "cancelUrl", required = false) String cancelUrl) {
        if (!tokenHelper.verify(orderCode, amount, returnUrl, cancelUrl, sig)) {
            return renderError(HttpStatus.FORBIDDEN, null,
                    "Liên kết không hợp lệ", "Chữ ký xác thực đơn hàng không hợp lệ.");
        }

        Optional<Order> maybeOrder = orderUseCases.findOrderByOrderCode(orderCode);
        if (maybeOrder.isEmpty()) {
            return renderError(HttpStatus.NOT_FOUND, null,
                    "Không tìm thấy đơn hàng", "Mã đơn hàng không tồn tại trong hệ thống.");
        }

        Order order = maybeOrder.get();
        if (order.getAmount().compareTo(amount) != 0) {
            return renderError(HttpStatus.FORBIDDEN, order.getPaymentProvider(),
                    "Sai lệch số tiền", "Số tiền xác nhận không khớp với đơn hàng.");
        }

        if (order.getStatus() == OrderStatus.PAID) {
            String callbackUrl = tokenHelper.buildCallbackRedirectUrl(
                    returnUrl, orderCode, order.getPaymentProvider(), "PAID");
            return htmlResponse(HttpStatus.OK, DemoCheckoutHtmlRenderer.renderResultPage(new ResultPageModel(
                    order.getPaymentProvider(), orderCode, order.getAmount(), null,
                    "Đơn hàng đã thanh toán",
                    "Đơn hàng #" + orderCode + " đã được xác nhận thanh toán trước đó. Bạn có thể quay lại trình duyệt.",
                    true,
                    callbackUrl
            )));
        }

        if (order.getStatus() != OrderStatus.PENDING || order.isExpiredAt(Instant.now())) {
            return renderError(HttpStatus.CONFLICT, order.getPaymentProvider(),
                    "Không thể xác nhận thanh toán",
                    "Đơn hàng #" + orderCode + " đang ở trạng thái " + order.getStatus() + " hoặc đã hết hạn.");
        }

        String normalizedAction = "FAILED".equalsIgnoreCase(action) ? "FAILED" : "PAID";
        boolean successful = "PAID".equals(normalizedAction);
        String txnId = "DEMO-" + normalizedAction + "-" + orderCode;
        String rawPayload = "{\"source\":\"demo-checkout\",\"orderCode\":" + orderCode
                + ",\"amount\":" + DemoCheckoutTokenHelper.normalizeAmount(order.getAmount())
                + ",\"action\":\"" + normalizedAction + "\"}";

        paymentWebhookUseCase.processTrustedNotification(
                order.getPaymentProvider(),
                new PaymentWebhookNotification(
                        orderCode,
                        order.getAmount(),
                        txnId,
                        order.getProviderOrderId(),
                        successful,
                        Instant.now()
                ),
                rawPayload
        );

        String targetRedirect = successful
                ? returnUrl
                : (cancelUrl != null && !cancelUrl.isBlank() ? cancelUrl : returnUrl);
        String callbackUrl = tokenHelper.buildCallbackRedirectUrl(
                targetRedirect, orderCode, order.getPaymentProvider(), normalizedAction);

        String title = successful ? "Thanh toán giả lập thành công" : "Đã ghi nhận thất bại";
        String detail = successful
                ? "Đơn hàng #" + orderCode + " đã chuyển sang trạng thái PAID và gửi callback xác nhận về hệ thống TalentAI. Trình duyệt trên máy tính sẽ tự động cập nhật."
                : "Đơn hàng #" + orderCode + " đã chuyển sang trạng thái FAILED và gửi callback về hệ thống TalentAI.";

        return htmlResponse(HttpStatus.OK, DemoCheckoutHtmlRenderer.renderResultPage(new ResultPageModel(
                order.getPaymentProvider(), orderCode, order.getAmount(), txnId,
                title, detail, successful, callbackUrl
        )));
    }

    private ResponseEntity<String> renderError(HttpStatus status, String provider, String title, String message) {
        return htmlResponse(status, DemoCheckoutHtmlRenderer.renderResultPage(
                new ResultPageModel(provider, null, null, null, title, message, false, "")));
    }

    private ResponseEntity<String> htmlResponse(HttpStatus status, String body) {
        return ResponseEntity.status(status).contentType(HTML_UTF8).body(body);
    }
}
