package com.searchjob.payment.adapter.in.web;

import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
import com.searchjob.payment.config.VietQrProperties;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Renders mobile-friendly, provider-themed HTML pages (MoMo / VietQR) for the demo checkout simulator
 * without inline scripts to remain safe against XSS.
 */
final class DemoCheckoutHtmlRenderer {

    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy").withZone(VIETNAM_ZONE);
    private static final Map<String, String> BANK_NAMES = Map.of(
            "970422", "MB Bank (Ngân hàng Quân đội)",
            "970436", "Vietcombank",
            "970415", "VietinBank",
            "970418", "BIDV",
            "970407", "Techcombank",
            "970416", "ACB",
            "970423", "TPBank",
            "970432", "VPBank"
    );

    private DemoCheckoutHtmlRenderer() {
    }

    static String renderOrderActionPage(
            Order order,
            String sig,
            String returnUrl,
            String cancelUrl,
            VietQrProperties vietQrProperties) {
        ProviderTheme theme = ProviderTheme.forProvider(order.getPaymentProvider());
        String escapedCode = escapeHtml(String.valueOf(order.getOrderCode()));
        String escapedAmount = escapeHtml(DemoCheckoutTokenHelper.normalizeAmount(order.getAmount()));
        String escapedDisplayAmount = escapeHtml(formatVnd(order.getAmount()));
        String escapedDesc = escapeHtml(order.getDescription() != null ? order.getDescription() : "");
        String escapedSig = escapeHtml(sig);
        String escapedReturn = escapeHtml(returnUrl != null ? returnUrl : "");
        String escapedCancel = escapeHtml(cancelUrl != null ? cancelUrl : "");
        boolean expired = order.isExpiredAt(Instant.now());
        boolean canAct = order.getStatus() == OrderStatus.PENDING && !expired;

        String providerRows = buildProviderSpecificRows(order, vietQrProperties);
        String expiryRow = order.getExpiresAt() != null
                ? "<div class=\"row\"><span>Hạn thanh toán</span><strong>"
                + escapeHtml(TIME_FORMATTER.format(order.getExpiresAt())) + "</strong></div>"
                : "";

        String actionSection = canAct
                ? buildActionButtons(theme, escapedCode, escapedAmount, escapedSig, escapedReturn, escapedCancel)
                : buildInactiveNotice(order, expired);

        String body = """
                <div class="hero" style="background: %s;">
                  <div class="hero-top">
                    <span class="logo-pill">%s</span>
                    <span class="env-pill">DEMO SANDBOX</span>
                  </div>
                  <div class="hero-title">%s</div>
                  <div class="hero-amount">%s</div>
                  <div class="hero-sub">Đơn hàng #%s · TalentAI Platform</div>
                </div>
                <div class="card-body">
                  <div class="summary">
                    <div class="row"><span>Nhà cung cấp</span><strong>TalentAI Platform</strong></div>
                    <div class="row"><span>Mã đơn hàng</span><strong>#%s</strong></div>
                    <div class="row"><span>Nội dung</span><strong>%s</strong></div>
                    %s
                    %s
                    <div class="row"><span>Trạng thái</span><strong class="status-pill">%s</strong></div>
                  </div>
                  %s
                  <p class="hint">Quét QR trên điện thoại hoặc xác nhận trực tiếp tại đây. Hệ thống sẽ gửi callback về web ngay sau khi xác nhận.</p>
                </div>
                """.formatted(
                theme.heroGradient(),
                escapeHtml(theme.logoText()),
                escapeHtml(theme.portalTitle()),
                escapedDisplayAmount,
                escapedCode,
                escapedCode,
                escapedDesc,
                providerRows,
                expiryRow,
                escapeHtml(order.getStatus().name()),
                actionSection
        );

        return wrapHtml(theme.portalTitle() + " #" + escapedCode, body, "");
    }

    static String renderResultPage(ResultPageModel model) {
        ProviderTheme theme = ProviderTheme.forProvider(model.provider());
        String badgeClass = model.positive() ? "badge badge-ok" : "badge badge-err";
        String badgeLabel = model.positive() ? "HOÀN TẤT" : "THÔNG BÁO";
        String iconSymbol = model.positive() ? "&#10003;" : "&#33;";
        String iconClass = model.positive() ? "result-icon ok" : "result-icon err";

        String detailsHtml = "";
        if (model.orderCode() != null) {
            detailsHtml = """
                    <div class="summary">
                      <div class="row"><span>Cổng thanh toán</span><strong>%s</strong></div>
                      <div class="row"><span>Mã đơn hàng</span><strong>#%s</strong></div>
                      <div class="row"><span>Số tiền</span><strong>%s</strong></div>
                      %s
                    </div>
                    """.formatted(
                    escapeHtml(theme.displayName()),
                    escapeHtml(String.valueOf(model.orderCode())),
                    escapeHtml(model.amount() != null ? formatVnd(model.amount()) : "—"),
                    model.transactionId() != null && !model.transactionId().isBlank()
                            ? "<div class=\"row\"><span>Mã giao dịch</span><strong>"
                            + escapeHtml(model.transactionId()) + "</strong></div>"
                            : ""
            );
        }

        String callbackSection = "";
        String metaRefresh = "";
        if (model.callbackUrl() != null && !model.callbackUrl().isBlank()) {
            String escapedCallback = escapeHtml(model.callbackUrl());
            metaRefresh = "<meta http-equiv=\"refresh\" content=\"3;url=" + escapedCallback + "\" />";
            callbackSection = """
                    <div class="actions" style="margin-top: 16px;">
                      <a class="btn btn-primary" style="background: %s;" href="%s">Quay về TalentAI ngay</a>
                    </div>
                    <p class="hint">Đang tự động chuyển hướng về trang TalentAI sau 3 giây...</p>
                    """.formatted(theme.primaryColor(), escapedCallback);
        }

        String body = """
                <div class="card-body" style="padding-top: 28px;">
                  <div class="%s">%s</div>
                  <div class="%s">%s</div>
                  <h1>%s</h1>
                  <p class="msg">%s</p>
                  %s
                  %s
                </div>
                """.formatted(
                iconClass,
                iconSymbol,
                badgeClass,
                badgeLabel,
                escapeHtml(model.title()),
                escapeHtml(model.message()),
                detailsHtml,
                callbackSection
        );

        return wrapHtml(model.title(), body, metaRefresh);
    }

    private static String buildProviderSpecificRows(Order order, VietQrProperties vietQrProperties) {
        if (ProviderTheme.isMomo(order.getPaymentProvider())) {
            return "<div class=\"row\"><span>Phương thức</span><strong>Ví điện tử MoMo (QR / App)</strong></div>";
        }
        StringBuilder rows = new StringBuilder();
        rows.append("<div class=\"row\"><span>Phương thức</span><strong>Chuyển khoản VietQR · Napas 247</strong></div>");
        if (vietQrProperties != null) {
            if (hasText(vietQrProperties.getBankId())) {
                rows.append("<div class=\"row\"><span>Ngân hàng</span><strong>")
                        .append(escapeHtml(resolveBankLabel(vietQrProperties.getBankId())))
                        .append("</strong></div>");
            }
            if (hasText(vietQrProperties.getAccountNo())) {
                rows.append("<div class=\"row\"><span>Số tài khoản</span><strong>")
                        .append(escapeHtml(vietQrProperties.getAccountNo().trim()))
                        .append("</strong></div>");
            }
            if (hasText(vietQrProperties.getAccountName())) {
                rows.append("<div class=\"row\"><span>Chủ tài khoản</span><strong>")
                        .append(escapeHtml(vietQrProperties.getAccountName().trim()))
                        .append("</strong></div>");
            }
        }
        return rows.toString();
    }

    private static String buildActionButtons(
            ProviderTheme theme,
            String escapedCode,
            String escapedAmount,
            String escapedSig,
            String escapedReturn,
            String escapedCancel) {
        String hiddenRedirectInputs = "";
        if (!escapedReturn.isEmpty()) {
            hiddenRedirectInputs += "<input type=\"hidden\" name=\"returnUrl\" value=\"" + escapedReturn + "\" />";
        }
        if (!escapedCancel.isEmpty()) {
            hiddenRedirectInputs += "<input type=\"hidden\" name=\"cancelUrl\" value=\"" + escapedCancel + "\" />";
        }
        return """
                <div class="actions">
                  <form method="POST" action="/api/v1/webhooks/demo-checkout/confirm">
                    <input type="hidden" name="orderCode" value="%s" />
                    <input type="hidden" name="amount" value="%s" />
                    <input type="hidden" name="sig" value="%s" />
                    %s
                    <input type="hidden" name="action" value="PAID" />
                    <button type="submit" class="btn btn-primary" style="background: %s;">%s</button>
                  </form>
                  <form method="POST" action="/api/v1/webhooks/demo-checkout/confirm">
                    <input type="hidden" name="orderCode" value="%s" />
                    <input type="hidden" name="amount" value="%s" />
                    <input type="hidden" name="sig" value="%s" />
                    %s
                    <input type="hidden" name="action" value="FAILED" />
                    <button type="submit" class="btn btn-danger">Giả lập thanh toán thất bại</button>
                  </form>
                </div>
                """.formatted(
                escapedCode, escapedAmount, escapedSig, hiddenRedirectInputs,
                theme.primaryColor(), escapeHtml(theme.confirmButtonLabel()),
                escapedCode, escapedAmount, escapedSig, hiddenRedirectInputs
        );
    }

    private static String buildInactiveNotice(Order order, boolean expired) {
        String statusText = expired && order.getStatus() == OrderStatus.PENDING
                ? "EXPIRED"
                : order.getStatus().name();
        return "<div class=\"notice\">Đơn hàng hiện ở trạng thái <strong>"
                + escapeHtml(statusText) + "</strong>, không thể thao tác thêm.</div>";
    }

    private static String resolveBankLabel(String bankId) {
        String trimmed = bankId.trim();
        return BANK_NAMES.getOrDefault(trimmed, "Ngân hàng mã " + trimmed);
    }

    private static String wrapHtml(String pageTitle, String innerHtml, String extraHeadTags) {
        return """
                <!DOCTYPE html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  %s
                  <title>%s</title>
                  <style>
                    * { box-sizing: border-box; }
                    body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #eef2f7; color: #0f172a; padding: 16px; }
                    .card { max-width: 440px; margin: 20px auto; background: #ffffff; border-radius: 18px; overflow: hidden; box-shadow: 0 14px 36px rgba(15, 23, 42, 0.10); }
                    .hero { padding: 22px 22px 20px; color: #ffffff; }
                    .hero-top { display: flex; justify-content: space-between; align-items: center; gap: 8px; margin-bottom: 14px; }
                    .logo-pill { font-size: 13px; font-weight: 800; letter-spacing: 0.03em; background: rgba(255,255,255,0.22); padding: 5px 12px; border-radius: 999px; }
                    .env-pill { font-size: 11px; font-weight: 700; letter-spacing: 0.04em; background: rgba(15,23,42,0.28); padding: 4px 10px; border-radius: 999px; }
                    .hero-title { font-size: 15px; font-weight: 600; opacity: 0.94; }
                    .hero-amount { font-size: 30px; font-weight: 800; margin: 6px 0 4px; letter-spacing: -0.02em; }
                    .hero-sub { font-size: 12px; opacity: 0.88; }
                    .card-body { padding: 20px 22px 24px; }
                    .badge { display: inline-block; font-size: 12px; font-weight: 700; letter-spacing: 0.04em; padding: 4px 10px; border-radius: 999px; background: #e0f2fe; color: #0369a1; margin-bottom: 10px; }
                    .badge-ok { background: #dcfce7; color: #15803d; }
                    .badge-err { background: #fee2e2; color: #b91c1c; }
                    .result-icon { width: 52px; height: 52px; border-radius: 50%%; display: flex; align-items: center; justify-content: center; font-size: 26px; font-weight: 800; margin-bottom: 14px; }
                    .result-icon.ok { background: #dcfce7; color: #16a34a; }
                    .result-icon.err { background: #fee2e2; color: #dc2626; }
                    h1 { font-size: 20px; margin: 0 0 12px; line-height: 1.35; }
                    .summary { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 12px; padding: 12px 15px; margin: 16px 0 18px; }
                    .row { display: flex; justify-content: space-between; align-items: baseline; gap: 12px; padding: 8px 0; border-bottom: 1px dashed #e2e8f0; font-size: 13.5px; }
                    .row:last-child { border-bottom: none; }
                    .row span { color: #64748b; flex-shrink: 0; }
                    .row strong { text-align: right; word-break: break-word; }
                    .status-pill { color: #0f766e; }
                    .actions { display: grid; gap: 10px; }
                    .btn { display: block; text-align: center; text-decoration: none; width: 100%%; border: none; border-radius: 11px; padding: 13px 16px; font-size: 15px; font-weight: 700; cursor: pointer; }
                    .btn-primary { color: #ffffff; }
                    .btn-danger { background: #f1f5f9; color: #334155; border: 1px solid #cbd5e1; }
                    .notice, .msg { font-size: 14px; line-height: 1.55; color: #334155; background: #f8fafc; padding: 12px 14px; border-radius: 10px; margin: 0; }
                    .hint { margin: 14px 0 0; font-size: 12.5px; line-height: 1.5; color: #64748b; text-align: center; }
                  </style>
                </head>
                <body>
                  <main class="card">%s</main>
                </body>
                </html>
                """.formatted(extraHeadTags, escapeHtml(pageTitle), innerHtml);
    }

    private static String escapeHtml(String value) {
        return HtmlUtils.htmlEscape(value != null ? value : "", "UTF-8");
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String formatVnd(BigDecimal amount) {
        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"));
        return nf.format(amount) + " VNĐ";
    }

    record ResultPageModel(
            String provider,
            Long orderCode,
            BigDecimal amount,
            String transactionId,
            String title,
            String message,
            boolean positive,
            String callbackUrl
    ) {
    }

    private record ProviderTheme(
            String displayName,
            String logoText,
            String portalTitle,
            String confirmButtonLabel,
            String primaryColor,
            String heroGradient
    ) {
        static boolean isMomo(String provider) {
            return provider != null && "MOMO".equalsIgnoreCase(provider.trim());
        }

        static ProviderTheme forProvider(String provider) {
            if (isMomo(provider)) {
                return new ProviderTheme(
                        "Ví MoMo",
                        "MoMo Wallet",
                        "Cổng thanh toán Ví MoMo",
                        "Xác nhận thanh toán thành công (MoMo)",
                        "#a50064",
                        "linear-gradient(135deg, #a50064 0%, #d82d8b 100%)"
                );
            }
            return new ProviderTheme(
                    "VietQR / Ngân hàng",
                    "VietQR · Napas247",
                    "Cổng chuyển khoản VietQR",
                    "Xác nhận thanh toán thành công",
                    "#0f766e",
                    "linear-gradient(135deg, #0f4c81 0%, #0284c7 100%)"
            );
        }
    }
}
