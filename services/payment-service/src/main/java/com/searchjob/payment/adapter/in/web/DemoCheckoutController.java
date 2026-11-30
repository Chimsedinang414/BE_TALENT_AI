package com.searchjob.payment.adapter.in.web;

import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
import com.searchjob.payment.application.port.in.OrderUseCases;
import com.searchjob.payment.application.port.in.PaymentWebhookUseCase;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import io.swagger.v3.oas.annotations.Hidden;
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
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

/**
 * Opt-in HTML demo checkout controller allowing QR scans on mobile devices to simulate
 * payment success or failure without external bank webhook providers.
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

    public DemoCheckoutController(
            OrderUseCases orderUseCases,
            PaymentWebhookUseCase paymentWebhookUseCase,
            DemoCheckoutTokenHelper tokenHelper) {
        this.orderUseCases = orderUseCases;
        this.paymentWebhookUseCase = paymentWebhookUseCase;
        this.tokenHelper = tokenHelper;
    }

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> renderCheckoutPage(
            @RequestParam("orderCode") Long orderCode,
            @RequestParam("amount") BigDecimal amount,
            @RequestParam("sig") String sig) {
        if (!tokenHelper.verify(orderCode, amount, sig)) {
            return htmlResponse(HttpStatus.FORBIDDEN,
                    renderMessagePage("Liên kết không hợp lệ", "Chữ ký xác thực đơn hàng không hợp lệ hoặc đã bị thay đổi.", false));
        }

        Optional<Order> maybeOrder = orderUseCases.findOrderByOrderCode(orderCode);
        if (maybeOrder.isEmpty()) {
            return htmlResponse(HttpStatus.NOT_FOUND,
                    renderMessagePage("Không tìm thấy đơn hàng", "Mã đơn hàng không tồn tại trong hệ thống.", false));
        }

        Order order = maybeOrder.get();
        if (order.getAmount().compareTo(amount) != 0) {
            return htmlResponse(HttpStatus.FORBIDDEN,
                    renderMessagePage("Sai lệch số tiền", "Số tiền trên liên kết không khớp với giá trị đơn hàng.", false));
        }

        return htmlResponse(HttpStatus.OK, renderOrderActionPage(order, sig));
    }

    @PostMapping(value = "/confirm", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> confirmDemoPayment(
            @RequestParam("orderCode") Long orderCode,
            @RequestParam("amount") BigDecimal amount,
            @RequestParam("sig") String sig,
            @RequestParam(value = "action", defaultValue = "PAID") String action) {
        if (!tokenHelper.verify(orderCode, amount, sig)) {
            return htmlResponse(HttpStatus.FORBIDDEN,
                    renderMessagePage("Liên kết không hợp lệ", "Chữ ký xác thực đơn hàng không hợp lệ.", false));
        }

        Optional<Order> maybeOrder = orderUseCases.findOrderByOrderCode(orderCode);
        if (maybeOrder.isEmpty()) {
            return htmlResponse(HttpStatus.NOT_FOUND,
                    renderMessagePage("Không tìm thấy đơn hàng", "Mã đơn hàng không tồn tại trong hệ thống.", false));
        }

        Order order = maybeOrder.get();
        if (order.getAmount().compareTo(amount) != 0) {
            return htmlResponse(HttpStatus.FORBIDDEN,
                    renderMessagePage("Sai lệch số tiền", "Số tiền xác nhận không khớp với đơn hàng.", false));
        }

        if (order.getStatus() == OrderStatus.PAID) {
            return htmlResponse(HttpStatus.OK,
                    renderMessagePage("Đơn hàng đã thanh toán",
                            "Đơn hàng #" + orderCode + " đã được xác nhận thanh toán trước đó. Bạn có thể quay lại trình duyệt.",
                            true));
        }

        if (order.getStatus() != OrderStatus.PENDING || order.isExpiredAt(Instant.now())) {
            return htmlResponse(HttpStatus.CONFLICT,
                    renderMessagePage("Không thể xác nhận thanh toán",
                            "Đơn hàng #" + orderCode + " đang ở trạng thái " + order.getStatus() + " hoặc đã hết hạn.",
                            false));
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

        String title = successful ? "Thanh toán giả lập thành công" : "Đã ghi nhận thất bại";
        String detail = successful
                ? "Đơn hàng #" + orderCode + " (" + formatVnd(order.getAmount())
                + ") đã chuyển sang trạng thái PAID. Trình duyệt trên máy tính sẽ tự động cập nhật."
                : "Đơn hàng #" + orderCode + " đã chuyển sang trạng thái FAILED.";

        return htmlResponse(HttpStatus.OK, renderMessagePage(title, detail, successful));
    }

    private ResponseEntity<String> htmlResponse(HttpStatus status, String body) {
        return ResponseEntity.status(status).contentType(HTML_UTF8).body(body);
    }

    private String renderOrderActionPage(Order order, String sig) {
        String escapedCode = escapeHtml(String.valueOf(order.getOrderCode()));
        String escapedAmount = escapeHtml(DemoCheckoutTokenHelper.normalizeAmount(order.getAmount()));
        String escapedDisplayAmount = escapeHtml(formatVnd(order.getAmount()));
        String escapedDesc = escapeHtml(order.getDescription() != null ? order.getDescription() : "");
        String escapedSig = escapeHtml(sig);
        boolean expired = order.isExpiredAt(Instant.now());
        boolean canAct = order.getStatus() == OrderStatus.PENDING && !expired;

        String actionSection;
        if (canAct) {
            actionSection = """
                    <div class="actions">
                      <form method="POST" action="/api/v1/webhooks/demo-checkout/confirm">
                        <input type="hidden" name="orderCode" value="%s" />
                        <input type="hidden" name="amount" value="%s" />
                        <input type="hidden" name="sig" value="%s" />
                        <input type="hidden" name="action" value="PAID" />
                        <button type="submit" class="btn btn-success">Xác nhận thanh toán thành công</button>
                      </form>
                      <form method="POST" action="/api/v1/webhooks/demo-checkout/confirm">
                        <input type="hidden" name="orderCode" value="%s" />
                        <input type="hidden" name="amount" value="%s" />
                        <input type="hidden" name="sig" value="%s" />
                        <input type="hidden" name="action" value="FAILED" />
                        <button type="submit" class="btn btn-danger">Giả lập thanh toán thất bại</button>
                      </form>
                    </div>
                    """.formatted(escapedCode, escapedAmount, escapedSig, escapedCode, escapedAmount, escapedSig);
        } else {
            String statusText = expired && order.getStatus() == OrderStatus.PENDING
                    ? "EXPIRED"
                    : order.getStatus().name();
            actionSection = "<div class=\"notice\">Đơn hàng hiện ở trạng thái <strong>"
                    + escapeHtml(statusText) + "</strong>, không thể thao tác thêm.</div>";
        }

        String content = """
                <div class="badge">DEMO SANDBOX</div>
                <h1>Cổng thanh toán giả lập TalentAI</h1>
                <div class="summary">
                  <div class="row"><span>Mã đơn hàng</span><strong>#%s</strong></div>
                  <div class="row"><span>Nội dung</span><strong>%s</strong></div>
                  <div class="row"><span>Số tiền</span><strong class="amount">%s</strong></div>
                  <div class="row"><span>Trạng thái</span><strong>%s</strong></div>
                </div>
                %s
                """.formatted(
                escapedCode,
                escapedDesc,
                escapedDisplayAmount,
                escapeHtml(order.getStatus().name()),
                actionSection
        );

        return wrapHtml("Thanh toán giả lập #" + escapedCode, content);
    }

    private String renderMessagePage(String title, String message, boolean positive) {
        String badgeClass = positive ? "badge badge-ok" : "badge badge-err";
        String badgeLabel = positive ? "HOÀN TẤT" : "THÔNG BÁO";
        String content = """
                <div class="%s">%s</div>
                <h1>%s</h1>
                <p class="msg">%s</p>
                """.formatted(
                badgeClass,
                badgeLabel,
                escapeHtml(title),
                escapeHtml(message)
        );
        return wrapHtml(title, content);
    }

    private String wrapHtml(String pageTitle, String innerHtml) {
        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>%s</title>
                  <style>
                    * { box-sizing: border-box; }
                    body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #f3f6fb; color: #0f172a; padding: 24px 16px; }
                    .card { max-width: 440px; margin: 24px auto; background: #ffffff; border-radius: 16px; padding: 24px; box-shadow: 0 10px 30px rgba(15, 23, 42, 0.08); }
                    .badge { display: inline-block; font-size: 12px; font-weight: 700; letter-spacing: 0.04em; padding: 4px 10px; border-radius: 999px; background: #e0f2fe; color: #0369a1; margin-bottom: 12px; }
                    .badge-ok { background: #dcfce7; color: #15803d; }
                    .badge-err { background: #fee2e2; color: #b91c1c; }
                    h1 { font-size: 20px; margin: 0 0 16px; line-height: 1.35; }
                    .summary { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 12px; padding: 14px 16px; margin-bottom: 20px; }
                    .row { display: flex; justify-content: space-between; gap: 12px; padding: 8px 0; border-bottom: 1px dashed #e2e8f0; font-size: 14px; }
                    .row:last-child { border-bottom: none; }
                    .row span { color: #64748b; }
                    .amount { color: #0f766e; font-size: 16px; }
                    .actions { display: grid; gap: 10px; }
                    .btn { width: 100%%; border: none; border-radius: 10px; padding: 13px 16px; font-size: 15px; font-weight: 600; cursor: pointer; }
                    .btn-success { background: #16a34a; color: #ffffff; }
                    .btn-danger { background: #f1f5f9; color: #334155; border: 1px solid #cbd5e1; }
                    .notice, .msg { font-size: 14px; line-height: 1.55; color: #334155; background: #f8fafc; padding: 12px 14px; border-radius: 10px; margin: 0; }
                  </style>
                </head>
                <body>
                  <main class="card">%s</main>
                </body>
                </html>
                """.formatted(escapeHtml(pageTitle), innerHtml);
    }

    private static String escapeHtml(String value) {
        return HtmlUtils.htmlEscape(value != null ? value : "", "UTF-8");
    }

    private static String formatVnd(BigDecimal amount) {
        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"));
        return nf.format(amount) + " VNĐ";
    }
}
