package com.searchjob.payment.adapter.in.web;

import com.searchjob.payment.adapter.in.web.DemoCheckoutHtmlRenderer.PortalPageModel;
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
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Opt-in HTML demo checkout controller providing:
 * 1) A realistic MoMo / VietQR payment portal with QR code and live status polling,
 * 2) A mobile scan confirmation screen for real phones,
 * 3) Trusted webhook processing and callback redirect back to the frontend.
 */
@Hidden
@RestController
@RequestMapping("/api/v1/webhooks/demo-checkout")
@Profile("!prod")
@ConditionalOnProperty(name = "payment.demo-checkout.enabled", havingValue = "true")
public class DemoCheckoutController {

    private static final MediaType HTML_UTF8 = new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);
    private static final MediaType JS_UTF8 = new MediaType("application", "javascript", StandardCharsets.UTF_8);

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
    public ResponseEntity<String> renderPortalPage(
            @RequestParam("orderCode") Long orderCode,
            @RequestParam("amount") BigDecimal amount,
            @RequestParam("sig") String sig,
            @RequestParam(value = "returnUrl", required = false) String returnUrl,
            @RequestParam(value = "cancelUrl", required = false) String cancelUrl) {
        Optional<Order> validated = validateOrderRequest(orderCode, amount, returnUrl, cancelUrl, sig);
        if (validated.isEmpty()) {
            return renderValidationFailure(orderCode, amount, returnUrl, cancelUrl, sig);
        }

        Order order = validated.get();
        if (order.getStatus() != OrderStatus.PENDING || order.isExpiredAt(Instant.now())) {
            return renderTerminalStatusPage(order, returnUrl, cancelUrl, true);
        }

        String scanUrl = tokenHelper.buildScanUrl(orderCode, amount, returnUrl, cancelUrl);
        String statusUrl = buildRelativeStatusUrl(orderCode, amount, returnUrl, cancelUrl, sig);
        return htmlResponse(HttpStatus.OK, DemoCheckoutHtmlRenderer.renderPortalPage(
                new PortalPageModel(order, sig, returnUrl, cancelUrl, scanUrl, statusUrl, vietQrProperties)));
    }

    @GetMapping(value = "/scan", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> renderMobileScanPage(
            @RequestParam("orderCode") Long orderCode,
            @RequestParam("amount") BigDecimal amount,
            @RequestParam("sig") String sig,
            @RequestParam(value = "returnUrl", required = false) String returnUrl,
            @RequestParam(value = "cancelUrl", required = false) String cancelUrl) {
        Optional<Order> validated = validateOrderRequest(orderCode, amount, returnUrl, cancelUrl, sig);
        if (validated.isEmpty()) {
            return renderValidationFailure(orderCode, amount, returnUrl, cancelUrl, sig);
        }

        Order order = validated.get();
        return htmlResponse(HttpStatus.OK, DemoCheckoutHtmlRenderer.renderMobileScanPage(
                order, sig, returnUrl, cancelUrl, vietQrProperties));
    }

    @GetMapping(value = "/status", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> getPortalStatus(
            @RequestParam("orderCode") Long orderCode,
            @RequestParam("amount") BigDecimal amount,
            @RequestParam("sig") String sig,
            @RequestParam(value = "returnUrl", required = false) String returnUrl,
            @RequestParam(value = "cancelUrl", required = false) String cancelUrl) {
        Optional<Order> validated = validateOrderRequest(orderCode, amount, returnUrl, cancelUrl, sig);
        if (validated.isEmpty()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "INVALID_SIGNATURE"));
        }

        Order order = validated.get();
        boolean expired = order.getStatus() == OrderStatus.PENDING && order.isExpiredAt(Instant.now());
        String effectiveStatus = expired ? "EXPIRED" : order.getStatus().name();
        String redirectUrl = "";
        if (order.getStatus() == OrderStatus.PAID) {
            redirectUrl = tokenHelper.buildCallbackRedirectUrl(
                    returnUrl, orderCode, order.getPaymentProvider(), "PAID");
        } else if (order.getStatus() == OrderStatus.FAILED
                || order.getStatus() == OrderStatus.CANCELLED
                || expired) {
            String target = hasText(cancelUrl) ? cancelUrl : returnUrl;
            redirectUrl = tokenHelper.buildCallbackRedirectUrl(
                    target, orderCode, order.getPaymentProvider(), effectiveStatus);
        }

        return ResponseEntity.ok(Map.of(
                "orderCode", orderCode,
                "status", effectiveStatus,
                "redirectUrl", redirectUrl
        ));
    }

    @GetMapping(value = "/portal.js", produces = "application/javascript")
    public ResponseEntity<String> getPortalScript() {
        return ResponseEntity.ok()
                .contentType(JS_UTF8)
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES))
                .body(DemoCheckoutHtmlRenderer.portalScript());
    }

    @PostMapping(value = "/confirm", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> confirmDemoPayment(
            @RequestParam("orderCode") Long orderCode,
            @RequestParam("amount") BigDecimal amount,
            @RequestParam("sig") String sig,
            @RequestParam(value = "action", defaultValue = "PAID") String action,
            @RequestParam(value = "returnUrl", required = false) String returnUrl,
            @RequestParam(value = "cancelUrl", required = false) String cancelUrl,
            @RequestParam(value = "autoRedirect", defaultValue = "false") boolean autoRedirect) {
        Optional<Order> validated = validateOrderRequest(orderCode, amount, returnUrl, cancelUrl, sig);
        if (validated.isEmpty()) {
            return renderValidationFailure(orderCode, amount, returnUrl, cancelUrl, sig);
        }

        Order order = validated.get();
        if (order.getStatus() == OrderStatus.PAID) {
            String callbackUrl = tokenHelper.buildCallbackRedirectUrl(
                    returnUrl, orderCode, order.getPaymentProvider(), "PAID");
            return htmlResponse(HttpStatus.OK, DemoCheckoutHtmlRenderer.renderResultPage(new ResultPageModel(
                    order.getPaymentProvider(), orderCode, order.getAmount(), null,
                    "Đơn hàng đã thanh toán",
                    "Đơn hàng #" + orderCode + " đã được xác nhận thanh toán trước đó. Bạn có thể quay lại trình duyệt.",
                    true,
                    callbackUrl,
                    true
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
                : (hasText(cancelUrl) ? cancelUrl : returnUrl);
        String callbackUrl = tokenHelper.buildCallbackRedirectUrl(
                targetRedirect, orderCode, order.getPaymentProvider(), normalizedAction);

        String title = successful ? "Thanh toán giả lập thành công" : "Đã ghi nhận thất bại";
        String detail = successful
                ? "Đơn hàng #" + orderCode + " đã chuyển sang trạng thái PAID và gửi callback xác nhận về hệ thống TalentAI. Trình duyệt trên máy tính sẽ tự động cập nhật."
                : "Đơn hàng #" + orderCode + " đã chuyển sang trạng thái FAILED và gửi callback về hệ thống TalentAI.";

        return htmlResponse(HttpStatus.OK, DemoCheckoutHtmlRenderer.renderResultPage(new ResultPageModel(
                order.getPaymentProvider(), orderCode, order.getAmount(), txnId,
                title, detail, successful, callbackUrl, autoRedirect
        )));
    }

    private Optional<Order> validateOrderRequest(
            Long orderCode,
            BigDecimal amount,
            String returnUrl,
            String cancelUrl,
            String sig) {
        if (!tokenHelper.verify(orderCode, amount, returnUrl, cancelUrl, sig)) {
            return Optional.empty();
        }
        Optional<Order> maybeOrder = orderUseCases.findOrderByOrderCode(orderCode);
        if (maybeOrder.isEmpty()) {
            return Optional.empty();
        }
        Order order = maybeOrder.get();
        if (order.getAmount().compareTo(amount) != 0) {
            return Optional.empty();
        }
        return Optional.of(order);
    }

    private ResponseEntity<String> renderValidationFailure(
            Long orderCode,
            BigDecimal amount,
            String returnUrl,
            String cancelUrl,
            String sig) {
        if (!tokenHelper.verify(orderCode, amount, returnUrl, cancelUrl, sig)) {
            return renderError(HttpStatus.FORBIDDEN, null,
                    "Liên kết không hợp lệ", "Chữ ký xác thực đơn hàng không hợp lệ hoặc đã bị thay đổi.");
        }
        Optional<Order> maybeOrder = orderUseCases.findOrderByOrderCode(orderCode);
        if (maybeOrder.isEmpty()) {
            return renderError(HttpStatus.NOT_FOUND, null,
                    "Không tìm thấy đơn hàng", "Mã đơn hàng không tồn tại trong hệ thống.");
        }
        return renderError(HttpStatus.FORBIDDEN, maybeOrder.get().getPaymentProvider(),
                "Sai lệch số tiền", "Số tiền trên liên kết không khớp với giá trị đơn hàng.");
    }

    private ResponseEntity<String> renderTerminalStatusPage(
            Order order,
            String returnUrl,
            String cancelUrl,
            boolean autoRedirect) {
        boolean paid = order.getStatus() == OrderStatus.PAID;
        String effectiveStatus = order.getStatus() == OrderStatus.PENDING ? "EXPIRED" : order.getStatus().name();
        String target = paid ? returnUrl : (hasText(cancelUrl) ? cancelUrl : returnUrl);
        String callbackUrl = tokenHelper.buildCallbackRedirectUrl(
                target, order.getOrderCode(), order.getPaymentProvider(), effectiveStatus);
        String title = paid ? "Thanh toán giả lập thành công" : "Đơn hàng đã kết thúc";
        String message = paid
                ? "Đơn hàng #" + order.getOrderCode() + " đã được thanh toán thành công."
                : "Đơn hàng #" + order.getOrderCode() + " hiện ở trạng thái " + effectiveStatus + ".";
        return htmlResponse(HttpStatus.OK, DemoCheckoutHtmlRenderer.renderResultPage(new ResultPageModel(
                order.getPaymentProvider(), order.getOrderCode(), order.getAmount(), null,
                title, message, paid, callbackUrl, autoRedirect
        )));
    }

    private String buildRelativeStatusUrl(
            Long orderCode,
            BigDecimal amount,
            String returnUrl,
            String cancelUrl,
            String sig) {
        StringBuilder sb = new StringBuilder("/api/v1/webhooks/demo-checkout/status?orderCode=")
                .append(orderCode)
                .append("&amount=").append(DemoCheckoutTokenHelper.normalizeAmount(amount));
        String safeReturn = DemoCheckoutTokenHelper.sanitizeRedirectUrl(returnUrl);
        String safeCancel = DemoCheckoutTokenHelper.sanitizeRedirectUrl(cancelUrl);
        if (!safeReturn.isEmpty()) {
            sb.append("&returnUrl=").append(URLEncoder.encode(safeReturn, StandardCharsets.UTF_8));
        }
        if (!safeCancel.isEmpty()) {
            sb.append("&cancelUrl=").append(URLEncoder.encode(safeCancel, StandardCharsets.UTF_8));
        }
        sb.append("&sig=").append(URLEncoder.encode(sig.trim(), StandardCharsets.UTF_8));
        return sb.toString();
    }

    private ResponseEntity<String> renderError(HttpStatus status, String provider, String title, String message) {
        return htmlResponse(status, DemoCheckoutHtmlRenderer.renderResultPage(
                new ResultPageModel(provider, null, null, null, title, message, false, "", false)));
    }

    private ResponseEntity<String> htmlResponse(HttpStatus status, String body) {
        return ResponseEntity.status(status).contentType(HTML_UTF8).body(body);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
