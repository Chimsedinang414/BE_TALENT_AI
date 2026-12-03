package com.searchjob.payment.adapter.in.web;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.searchjob.payment.adapter.out.gateway.DemoCheckoutTokenHelper;
import com.searchjob.payment.config.VietQrProperties;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Renders realistic desktop gateway portals (with inline SVG QR + live polling) and mobile QR scan
 * confirmation pages for MoMo and VietQR demo checkout flows.
 */
final class DemoCheckoutHtmlRenderer {

    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy").withZone(VIETNAM_ZONE);
    private static final Map<String, String> BANK_NAMES = Map.of(
            "970422", "MB Bank",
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

    static String renderPortalPage(PortalPageModel model) {
        Order order = model.order();
        boolean isMomo = ProviderTheme.isMomo(order.getPaymentProvider());
        ProviderTheme theme = ProviderTheme.forProvider(order.getPaymentProvider());
        String escapedCode = escapeHtml(String.valueOf(order.getOrderCode()));
        String escapedAmount = escapeHtml(DemoCheckoutTokenHelper.normalizeAmount(order.getAmount()));
        String escapedDisplayAmount = escapeHtml(formatVnd(order.getAmount()));
        String escapedDesc = escapeHtml(order.getDescription() != null ? order.getDescription() : "Thanh toán đơn hàng");
        String escapedSig = escapeHtml(model.sig());
        String escapedReturn = escapeHtml(model.returnUrl() != null ? model.returnUrl() : "");
        String escapedCancel = escapeHtml(model.cancelUrl() != null ? model.cancelUrl() : "");
        String escapedScanUrl = escapeHtml(model.scanUrl());
        String escapedStatusUrl = escapeHtml(model.statusUrl());
        long expiresEpochSec = order.getExpiresAt() != null
                ? order.getExpiresAt().getEpochSecond()
                : Instant.now().plusSeconds(900).getEpochSecond();

        String qrSvg = generateQrSvg(model.scanUrl());
        String countdownText = formatCountdown(order.getExpiresAt());
        String hiddenRedirectInputs = buildHiddenRedirectInputs(escapedReturn, escapedCancel);

        String cancelForm = """
                <form method="POST" action="/api/v1/webhooks/demo-checkout/confirm" class="back-form">
                  <input type="hidden" name="orderCode" value="%s" />
                  <input type="hidden" name="amount" value="%s" />
                  <input type="hidden" name="sig" value="%s" />
                  %s
                  <input type="hidden" name="action" value="FAILED" />
                  <input type="hidden" name="autoRedirect" value="true" />
                  <button type="submit" class="back-link">&larr; Quay lại</button>
                </form>
                """.formatted(escapedCode, escapedAmount, escapedSig, hiddenRedirectInputs);

        String leftSidebar = isMomo
                ? buildMomoSidebar(countdownText, escapedDisplayAmount, escapedDesc, escapedCode, cancelForm)
                : buildVietQrSidebar(countdownText, escapedDisplayAmount, escapedCode, model.vietQrProperties(), cancelForm);

        String rightPanel = isMomo
                ? buildMomoQrPanel(qrSvg, escapedScanUrl)
                : buildVietQrPanel(qrSvg, escapedDisplayAmount, escapedScanUrl, model.vietQrProperties());

        String body = """
                <div class="portal-shell">
                  <aside class="portal-sidebar" style="background: %s;">
                    %s
                  </aside>
                  <section class="portal-main">
                    %s
                  </section>
                </div>
                <script src="/api/v1/webhooks/demo-checkout/portal.js"></script>
                """.formatted(theme.sidebarBackground(), leftSidebar, rightPanel);

        return wrapHtml(
                theme.portalTitle() + " #" + escapedCode,
                body,
                "<noscript><meta http-equiv=\"refresh\" content=\"3\" /></noscript>",
                "portal-card",
                "id=\"portal-root\" data-status-url=\"" + escapedStatusUrl
                        + "\" data-expires-epoch=\"" + expiresEpochSec + "\""
        );
    }

    static String renderMobileScanPage(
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
                ? buildMobileActionButtons(theme, escapedCode, escapedAmount, escapedSig, escapedReturn, escapedCancel)
                : buildInactiveNotice(order, expired);

        String body = """
                <div class="hero" style="background: %s;">
                  <div class="hero-top">
                    <span class="logo-pill">%s</span>
                    <span class="env-pill">XÁC NHẬN TRÊN ĐIỆN THOẠI</span>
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
                  <p class="hint">Bấm <strong>Thanh toán</strong> hoặc <strong>Hủy</strong> để gửi callback xác thực về trình duyệt web.</p>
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

        return wrapHtml(theme.portalTitle() + " #" + escapedCode, body, "", "card", "");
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
            if (model.autoRedirect()) {
                metaRefresh = "<meta http-equiv=\"refresh\" content=\"2;url=" + escapedCallback + "\" />";
            }
            callbackSection = """
                    <div class="actions" style="margin-top: 16px;">
                      <a class="btn btn-primary" style="background: %s;" href="%s">Quay về TalentAI ngay</a>
                    </div>
                    <p class="hint">%s</p>
                    """.formatted(
                    theme.primaryColor(),
                    escapedCallback,
                    model.autoRedirect()
                            ? "Đang tự động chuyển hướng về trang TalentAI..."
                            : "Bạn có thể đóng trang này trên điện thoại hoặc bấm nút trên để mở TalentAI."
            );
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

        return wrapHtml(model.title(), body, metaRefresh, "card", "");
    }

    static String portalScript() {
        return """
                (function () {
                  var root = document.getElementById('portal-root');
                  if (!root) return;
                  var statusUrl = root.getAttribute('data-status-url');
                  var expiresEpoch = parseInt(root.getAttribute('data-expires-epoch') || '0', 10);
                  var countdownEl = document.getElementById('countdown');
                  var statusEl = document.getElementById('poll-status');
                  var done = false;

                  function updateCountdown() {
                    if (!countdownEl || !expiresEpoch) return;
                    var remaining = Math.max(0, expiresEpoch - Math.floor(Date.now() / 1000));
                    var mins = String(Math.floor(remaining / 60)).padStart(2, '0');
                    var secs = String(remaining % 60).padStart(2, '0');
                    countdownEl.textContent = mins + ':' + secs;
                  }

                  function pollStatus() {
                    if (done || !statusUrl) return;
                    fetch(statusUrl, { cache: 'no-store' })
                      .then(function (res) { return res.ok ? res.json() : null; })
                      .then(function (data) {
                        if (!data || !data.status || data.status === 'PENDING') return;
                        done = true;
                        if (statusEl) {
                          statusEl.textContent = data.status === 'PAID'
                            ? 'Thanh toán thành công! Đang chuyển hướng về TalentAI...'
                            : 'Giao dịch đã kết thúc (' + data.status + '). Đang chuyển hướng...';
                        }
                        if (data.redirectUrl) {
                          window.location.assign(data.redirectUrl);
                        } else {
                          window.location.reload();
                        }
                      })
                      .catch(function () {});
                  }

                  updateCountdown();
                  setInterval(updateCountdown, 1000);
                  setInterval(pollStatus, 2000);
                })();
                """;
    }

    private static String buildMomoSidebar(
            String countdownText,
            String escapedDisplayAmount,
            String escapedDesc,
            String escapedCode,
            String cancelForm) {
        return """
                <div class="sidebar-group">
                  <div class="sidebar-label">Đơn hàng hết hạn sau</div>
                  <div class="countdown-box" id="countdown">%s</div>
                </div>
                <div class="sidebar-group">
                  <div class="sidebar-label">Nhà cung cấp</div>
                  <div class="sidebar-value">TalentAI Platform</div>
                </div>
                <div class="sidebar-group">
                  <div class="sidebar-label">Số tiền</div>
                  <div class="sidebar-amount">%s</div>
                </div>
                <div class="sidebar-group">
                  <div class="sidebar-label">Thông tin</div>
                  <div class="sidebar-value">%s</div>
                </div>
                <div class="sidebar-group">
                  <div class="sidebar-label">Đơn hàng</div>
                  <div class="sidebar-value">#%s</div>
                </div>
                <div class="sidebar-footer">%s</div>
                """.formatted(countdownText, escapedDisplayAmount, escapedDesc, escapedCode, cancelForm);
    }

    private static String buildVietQrSidebar(
            String countdownText,
            String escapedDisplayAmount,
            String escapedCode,
            VietQrProperties props,
            String cancelForm) {
        String bankLabel = props != null && hasText(props.getBankId())
                ? escapeHtml(resolveBankLabel(props.getBankId()))
                : "MB Bank";
        String accountNo = props != null && hasText(props.getAccountNo())
                ? escapeHtml(props.getAccountNo().trim())
                : "0123456789";
        String accountName = props != null && hasText(props.getAccountName())
                ? escapeHtml(props.getAccountName().trim())
                : "TALENTAI";

        return """
                <div class="sidebar-group">
                  <div class="sidebar-label">Đơn hàng hết hạn sau</div>
                  <div class="countdown-box" id="countdown">%s</div>
                </div>
                <div class="sidebar-group">
                  <div class="sidebar-label">Ngân hàng thụ hưởng</div>
                  <div class="sidebar-value">%s</div>
                </div>
                <div class="sidebar-group">
                  <div class="sidebar-label">Số tài khoản</div>
                  <div class="sidebar-value">%s</div>
                </div>
                <div class="sidebar-group">
                  <div class="sidebar-label">Chủ tài khoản</div>
                  <div class="sidebar-value">%s</div>
                </div>
                <div class="sidebar-group">
                  <div class="sidebar-label">Số tiền</div>
                  <div class="sidebar-amount">%s</div>
                </div>
                <div class="sidebar-group">
                  <div class="sidebar-label">Nội dung chuyển khoản</div>
                  <div class="sidebar-value">#%s</div>
                </div>
                <div class="sidebar-footer">%s</div>
                """.formatted(countdownText, bankLabel, accountNo, accountName, escapedDisplayAmount, escapedCode, cancelForm);
    }

    private static String buildMomoQrPanel(String qrSvg, String escapedScanUrl) {
        return """
                <div class="brand-row">
                  <span class="momo-badge">mo<br/>mo</span>
                  <span class="env-tag">DEMO SANDBOX</span>
                  <span class="momo-badge">mo<br/>mo</span>
                </div>
                <h1 class="portal-heading" style="color: #a50064;">Quét mã để thanh toán</h1>
                <div class="qr-frame">%s</div>
                <p class="qr-guide">Sử dụng <strong>Camera điện thoại</strong> hỗ trợ QR code để quét mã.</p>
                <div class="poll-indicator">
                  <span class="spinner" style="border-top-color: #a50064;"></span>
                  <span id="poll-status">Đang chờ bạn quét ...</span>
                </div>
                <div class="divider"><span>Hoặc</span></div>
                <a class="direct-link" style="color: #a50064; border-color: #f3c4dd;" href="%s">Mở trang thanh toán trên trình duyệt này</a>
                """.formatted(qrSvg, escapedScanUrl);
    }

    private static String buildVietQrPanel(
            String qrSvg,
            String escapedDisplayAmount,
            String escapedScanUrl,
            VietQrProperties props) {
        String bankLabel = props != null && hasText(props.getBankId())
                ? escapeHtml(resolveBankLabel(props.getBankId()))
                : "MB Bank";
        return """
                <div class="vietqr-ticket">
                  <div class="vietqr-ticket-head">
                    <span class="vietqr-bank">%s</span>
                    <span class="vietqr-brand"><span class="v-red">V</span>IETQR</span>
                  </div>
                  <div class="qr-frame">%s</div>
                  <div class="napas-row"><span class="napas-text">napas</span> <span class="napas-247">247</span></div>
                  <div class="vietqr-amount-bar">
                    <span>Số tiền:</span>
                    <strong>%s</strong>
                  </div>
                </div>
                <div class="poll-indicator">
                  <span class="spinner" style="border-top-color: #4f46e5;"></span>
                  <span id="poll-status">Đang chờ bạn quét mã QR để thanh toán ...</span>
                </div>
                <div class="divider"><span>Hoặc</span></div>
                <a class="direct-link" style="color: #3730a3; border-color: #c7d2fe;" href="%s">Mở trang thanh toán trên trình duyệt này</a>
                """.formatted(bankLabel, qrSvg, escapedDisplayAmount, escapedScanUrl);
    }

    private static String buildProviderSpecificRows(Order order, VietQrProperties vietQrProperties) {
        if (ProviderTheme.isMomo(order.getPaymentProvider())) {
            return "<div class=\"row\"><span>Phương thức</span><strong>Ví điện tử MoMo (QR)</strong></div>";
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

    private static String buildMobileActionButtons(
            ProviderTheme theme,
            String escapedCode,
            String escapedAmount,
            String escapedSig,
            String escapedReturn,
            String escapedCancel) {
        String hiddenRedirectInputs = buildHiddenRedirectInputs(escapedReturn, escapedCancel);
        return """
                <div class="actions">
                  <form method="POST" action="/api/v1/webhooks/demo-checkout/confirm">
                    <input type="hidden" name="orderCode" value="%s" />
                    <input type="hidden" name="amount" value="%s" />
                    <input type="hidden" name="sig" value="%s" />
                    %s
                    <input type="hidden" name="action" value="PAID" />
                    <button type="submit" class="btn btn-primary" style="background: %s;">Thanh toán</button>
                  </form>
                  <form method="POST" action="/api/v1/webhooks/demo-checkout/confirm">
                    <input type="hidden" name="orderCode" value="%s" />
                    <input type="hidden" name="amount" value="%s" />
                    <input type="hidden" name="sig" value="%s" />
                    %s
                    <input type="hidden" name="action" value="FAILED" />
                    <button type="submit" class="btn btn-danger">Hủy</button>
                  </form>
                </div>
                """.formatted(
                escapedCode, escapedAmount, escapedSig, hiddenRedirectInputs,
                theme.primaryColor(),
                escapedCode, escapedAmount, escapedSig, hiddenRedirectInputs
        );
    }

    private static String buildHiddenRedirectInputs(String escapedReturn, String escapedCancel) {
        StringBuilder sb = new StringBuilder();
        if (!escapedReturn.isEmpty()) {
            sb.append("<input type=\"hidden\" name=\"returnUrl\" value=\"").append(escapedReturn).append("\" />");
        }
        if (!escapedCancel.isEmpty()) {
            sb.append("<input type=\"hidden\" name=\"cancelUrl\" value=\"").append(escapedCancel).append("\" />");
        }
        return sb.toString();
    }

    private static String buildInactiveNotice(Order order, boolean expired) {
        String statusText = expired && order.getStatus() == OrderStatus.PENDING
                ? "EXPIRED"
                : order.getStatus().name();
        return "<div class=\"notice\">Đơn hàng hiện ở trạng thái <strong>"
                + escapeHtml(statusText) + "</strong>, không thể thao tác thêm.</div>";
    }

    private static String generateQrSvg(String content) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            Map<EncodeHintType, Object> hints = Map.of(
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN, 2
            );
            BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, 0, 0, hints);
            int width = matrix.getWidth();
            int height = matrix.getHeight();
            StringBuilder path = new StringBuilder();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (matrix.get(x, y)) {
                        path.append('M').append(x).append(',').append(y).append("h1v1h-1z");
                    }
                }
            }
            return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + width + " " + height
                    + "\" class=\"qr-svg\" role=\"img\" aria-label=\"QR thanh toán\">"
                    + "<rect width=\"100%\" height=\"100%\" fill=\"#ffffff\"/>"
                    + "<path d=\"" + path + "\" fill=\"#0f172a\"/></svg>";
        } catch (WriterException e) {
            return "<div class=\"notice\">Không tạo được mã QR</div>";
        }
    }

    private static String formatCountdown(Instant expiresAt) {
        if (expiresAt == null) {
            return "15:00";
        }
        long seconds = Math.max(0L, Duration.between(Instant.now(), expiresAt).getSeconds());
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    private static String resolveBankLabel(String bankId) {
        String trimmed = bankId.trim();
        return BANK_NAMES.getOrDefault(trimmed, "Ngân hàng mã " + trimmed);
    }

    private static String wrapHtml(
            String pageTitle,
            String innerHtml,
            String extraHeadTags,
            String mainClass,
            String mainAttrs) {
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
                    body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #eef2f7; color: #0f172a; padding: 20px 14px; }
                    .card { max-width: 440px; margin: 20px auto; background: #ffffff; border-radius: 18px; overflow: hidden; box-shadow: 0 14px 36px rgba(15, 23, 42, 0.10); }
                    .portal-card { max-width: 780px; margin: 24px auto; background: #ffffff; border-radius: 16px; overflow: hidden; box-shadow: 0 18px 42px rgba(15, 23, 42, 0.12); }
                    .portal-shell { display: grid; grid-template-columns: 270px 1fr; min-height: 500px; }
                    .portal-sidebar { padding: 28px 22px; color: #ffffff; display: flex; flex-direction: column; gap: 18px; }
                    .sidebar-label { font-size: 12px; opacity: 0.85; margin-bottom: 4px; }
                    .sidebar-value { font-size: 14.5px; font-weight: 600; line-height: 1.4; word-break: break-word; }
                    .sidebar-amount { font-size: 24px; font-weight: 800; letter-spacing: -0.02em; }
                    .countdown-box { font-size: 28px; font-weight: 800; letter-spacing: 0.04em; }
                    .sidebar-footer { margin-top: auto; padding-top: 12px; }
                    .back-form { margin: 0; }
                    .back-link { background: transparent; border: none; color: #ffffff; font-size: 14px; font-weight: 600; cursor: pointer; padding: 6px 0; opacity: 0.92; }
                    .back-link:hover { opacity: 1; text-decoration: underline; }
                    .portal-main { padding: 26px 28px 28px; display: flex; flex-direction: column; align-items: center; text-align: center; }
                    .brand-row { width: 100%%; display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; }
                    .momo-badge { width: 46px; height: 46px; border-radius: 10px; background: #a50064; color: #ffffff; font-weight: 900; font-size: 13px; line-height: 1.05; display: inline-flex; align-items: center; justify-content: center; text-transform: lowercase; }
                    .env-tag { font-size: 11px; font-weight: 700; letter-spacing: 0.05em; color: #475569; background: #f1f5f9; padding: 4px 10px; border-radius: 999px; }
                    .portal-heading { font-size: 20px; font-weight: 700; margin: 6px 0 16px; }
                    .qr-frame { width: 236px; height: 236px; padding: 10px; background: #ffffff; border: 1px solid #e2e8f0; border-radius: 14px; display: flex; align-items: center; justify-content: center; }
                    .qr-svg { width: 100%%; height: 100%%; display: block; }
                    .qr-guide { font-size: 13.5px; color: #334155; margin: 14px 0 8px; max-width: 300px; line-height: 1.45; }
                    .poll-indicator { display: inline-flex; align-items: center; gap: 8px; font-size: 13.5px; color: #475569; font-weight: 500; margin-top: 6px; }
                    .spinner { width: 16px; height: 16px; border: 2.5px solid #cbd5e1; border-radius: 50%%; animation: spin 0.9s linear infinite; display: inline-block; }
                    @keyframes spin { to { transform: rotate(360deg); } }
                    .divider { width: 100%%; max-width: 320px; border-top: 1px solid #e2e8f0; margin: 18px 0 14px; position: relative; }
                    .divider span { position: relative; top: -11px; background: #ffffff; padding: 0 10px; font-size: 12px; color: #94a3b8; }
                    .direct-link { display: inline-block; padding: 9px 16px; border: 1px solid; border-radius: 9px; font-size: 13px; font-weight: 600; text-decoration: none; }
                    .vietqr-ticket { background: #ffffff; border: 1px solid #e2e8f0; border-radius: 16px; padding: 16px 20px; box-shadow: 0 8px 24px rgba(15, 23, 42, 0.06); display: flex; flex-direction: column; align-items: center; margin-bottom: 14px; }
                    .vietqr-ticket-head { width: 100%%; display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; font-weight: 800; font-size: 15px; }
                    .vietqr-bank { color: #312e81; }
                    .vietqr-brand { color: #1e3a8a; letter-spacing: 0.02em; }
                    .v-red { color: #dc2626; }
                    .napas-row { margin: 10px 0 8px; font-size: 17px; font-weight: 800; font-style: italic; }
                    .napas-text { color: #1e3a8a; }
                    .napas-247 { color: #84cc16; }
                    .vietqr-amount-bar { width: 100%%; border-top: 1px dashed #cbd5e1; padding-top: 10px; display: flex; justify-content: space-between; align-items: center; font-size: 14px; color: #475569; }
                    .vietqr-amount-bar strong { color: #5b21b6; font-size: 16px; }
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
                    @media (max-width: 700px) {
                      .portal-shell { grid-template-columns: 1fr; }
                      .portal-sidebar { gap: 12px; padding: 20px; }
                      .portal-main { padding: 22px 18px 24px; }
                    }
                  </style>
                </head>
                <body>
                  <main class="%s" %s>%s</main>
                </body>
                </html>
                """.formatted(extraHeadTags, escapeHtml(pageTitle), mainClass, mainAttrs, innerHtml);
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

    record PortalPageModel(
            Order order,
            String sig,
            String returnUrl,
            String cancelUrl,
            String scanUrl,
            String statusUrl,
            VietQrProperties vietQrProperties
    ) {
    }

    record ResultPageModel(
            String provider,
            Long orderCode,
            BigDecimal amount,
            String transactionId,
            String title,
            String message,
            boolean positive,
            String callbackUrl,
            boolean autoRedirect
    ) {
    }

    private record ProviderTheme(
            String displayName,
            String logoText,
            String portalTitle,
            String primaryColor,
            String heroGradient,
            String sidebarBackground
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
                        "#a50064",
                        "linear-gradient(135deg, #a50064 0%, #d82d8b 100%)",
                        "#ae2070"
                );
            }
            return new ProviderTheme(
                    "VietQR / Ngân hàng",
                    "VietQR · Napas247",
                    "Cổng chuyển khoản VietQR",
                    "#4f46e5",
                    "linear-gradient(135deg, #3b1d8a 0%, #0284c7 100%)",
                    "linear-gradient(160deg, #3b1d8a 0%, #5b21b6 100%)"
            );
        }
    }
}
