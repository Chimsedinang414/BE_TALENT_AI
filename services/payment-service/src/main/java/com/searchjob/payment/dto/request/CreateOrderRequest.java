package com.searchjob.payment.dto.request;

import com.searchjob.payment.entity.ItemType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.AssertTrue;

import java.math.BigDecimal;

@Schema(description = "Yêu cầu tạo đơn hàng thanh toán")
public record CreateOrderRequest(
        @NotNull(message = "itemType is required")
        @Schema(description = "Loại sản phẩm/dịch vụ mua", example = "SUBSCRIPTION")
        ItemType itemType,

        @NotBlank(message = "itemId is required")
        @Size(max = 100, message = "itemId must not exceed 100 characters")
        @Schema(description = "Mã định danh gói hoặc tin tuyển dụng", example = "4a7f01c8-8924-42b7-a38f-9a489d81d290")
        String itemId,

        @NotNull(message = "amount is required")
        @Positive(message = "amount must be greater than 0")
        @Digits(integer = 13, fraction = 2, message = "amount exceeds the supported VND precision")
        @Schema(description = "Số tiền thanh toán (VND)", example = "499000")
        BigDecimal amount,

        @Size(max = 255, message = "description must not exceed 255 characters")
        @Schema(description = "Nội dung/mô tả đơn hàng", example = "Thanh toan goi Basic TalentAI")
        String description,

        @Schema(description = "Cổng thanh toán: PAYOS, MOMO hoặc ZALOPAY (mặc định PAYOS)",
                example = "MOMO", allowableValues = {"PAYOS", "MOMO", "ZALOPAY"})
        @Pattern(regexp = "(?i)PAYOS|MOMO|ZALOPAY", message = "paymentMethod must be PAYOS, MOMO, or ZALOPAY")
        String paymentMethod,

        @NotBlank(message = "returnUrl is required")
        @Pattern(regexp = "^https?://[a-zA-Z0-9.-]+(:[0-9]+)?(/.*)?$", message = "returnUrl must be a valid HTTP or HTTPS URL")
        @Schema(description = "URL chuyển hướng khi thanh toán thành công", example = "https://talentai.vn/recruiter/billing/success")
        String returnUrl,

        @NotBlank(message = "cancelUrl is required")
        @Pattern(regexp = "^https?://[a-zA-Z0-9.-]+(:[0-9]+)?(/.*)?$", message = "cancelUrl must be a valid HTTP or HTTPS URL")
        @Schema(description = "URL chuyển hướng khi hủy giao dịch", example = "https://talentai.vn/recruiter/billing/cancel")
        String cancelUrl
) {
    @AssertTrue(message = "amount must be a whole VND value")
    public boolean isWholeVndAmount() {
        return amount == null || amount.stripTrailingZeros().scale() <= 0;
    }
}
