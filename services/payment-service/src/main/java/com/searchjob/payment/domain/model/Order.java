package com.searchjob.payment.domain.model;

import com.searchjob.payment.domain.exception.InvalidOrderStateException;
import com.searchjob.payment.domain.exception.UnauthorizedOrderAccessException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Pure domain aggregate representing a payment order and its state transitions. */
public class Order {

    private UUID id;
    private Long orderCode;
    private UUID userId;

    private UUID companyId;

    private com.searchjob.payment.domain.model.PurchasedPlan planSnapshot;
    private String userEmail;
    private ItemType itemType;
    private String itemId;
    private String paymentProvider = "VIETQR";
    private String providerOrderId;
    private BigDecimal amount;
    private String currency;
    private String description;
    private OrderStatus status;
    private String paymentUrl;
    private String qrCodeUrl;
    private String appToAppToken;
    private Instant expiresAt;
    private Instant createdAt;
    private Instant updatedAt;

    public Order() {
    }

    public Order(UUID id, Long orderCode, UUID userId, ItemType itemType, String itemId,
                 BigDecimal amount, String currency, String description, OrderStatus status,
                 String paymentUrl, String qrCodeUrl, Instant expiresAt) {
        this.id = id != null ? id : UUID.randomUUID();
        this.orderCode = orderCode;
        this.userId = userId;
        this.itemType = itemType;
        this.itemId = itemId;
        this.amount = amount;
        this.currency = currency != null ? currency : "VND";
        this.description = description;
        this.status = status != null ? status : OrderStatus.CREATED;
        this.paymentUrl = paymentUrl;
        this.qrCodeUrl = qrCodeUrl;
        this.expiresAt = expiresAt;
    }

    public void assertOwnedBy(UUID actorUserId, boolean isAdmin, String deniedMessage) {
        if (!isAdmin && !Objects.equals(this.userId, actorUserId)) {
            throw new UnauthorizedOrderAccessException(deniedMessage);
        }
    }

    public void attachPaymentLink(String paymentUrl, String qrCodeUrl, String providerOrderId) {
        attachPaymentLink(paymentUrl, qrCodeUrl, providerOrderId, null);
    }

    public void attachPaymentLink(String paymentUrl, String qrCodeUrl, String providerOrderId,
                                  String appToAppToken) {
        this.paymentUrl = paymentUrl;
        this.qrCodeUrl = qrCodeUrl;
        this.providerOrderId = providerOrderId;
        this.appToAppToken = appToAppToken;
    }

    public void cancel() {
        if (this.status != OrderStatus.PENDING && this.status != OrderStatus.CREATED) {
            throw new InvalidOrderStateException(
                    "Chỉ có thể hủy đơn hàng ở trạng thái PENDING. Trạng thái hiện tại: " + this.status);
        }
        this.status = OrderStatus.CANCELLED;
        this.appToAppToken = null;
    }

    public void markPaid() {
        this.status = OrderStatus.PAID;
        this.appToAppToken = null;
    }

    public void markFailed() {
        this.status = OrderStatus.FAILED;
        this.appToAppToken = null;
    }

    public void markExpired() {
        this.status = OrderStatus.EXPIRED;
        this.appToAppToken = null;
    }

    public void markRefundPending() {
        this.status = OrderStatus.REFUND_PENDING;
    }

    public void markRefunded() {
        this.status = OrderStatus.REFUNDED;
    }

    public boolean isExpiredAt(Instant referenceTime) {
        return this.expiresAt != null && referenceTime != null && this.expiresAt.isBefore(referenceTime);
    }

    public void assertEligibleForAdminRefund() {
        if (this.status == OrderStatus.REFUNDED) {
            throw new InvalidOrderStateException("Order " + this.orderCode + " has already been refunded");
        }
        if (this.status != OrderStatus.PAID && this.status != OrderStatus.REFUND_PENDING) {
            throw new InvalidOrderStateException(
                    "Chỉ có thể hoàn tiền cho đơn hàng ở trạng thái PAID hoặc REFUND_PENDING. Trạng thái hiện tại: " + this.status);
        }
    }

    public void assertEligibleForManualRefundCompletion() {
        if (this.status == OrderStatus.REFUNDED) {
            throw new InvalidOrderStateException("Order " + this.orderCode + " has already been refunded");
        }
        if (this.status != OrderStatus.REFUND_PENDING) {
            throw new InvalidOrderStateException(
                    "Chỉ có thể xác nhận hoàn tiền thủ công cho đơn hàng ở trạng thái REFUND_PENDING. Trạng thái hiện tại: " + this.status);
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public Long getOrderCode() { return orderCode; }
    public void setOrderCode(Long orderCode) { this.orderCode = orderCode; }
    public UUID getCompanyId() { return companyId; }
    public void setCompanyId(UUID value) { companyId = value; }
    public com.searchjob.payment.domain.model.PurchasedPlan getPlanSnapshot() { return planSnapshot; }
    public void setPlanSnapshot(com.searchjob.payment.domain.model.PurchasedPlan value) { planSnapshot = value; }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public String getUserEmail() { return userEmail; }
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; }
    public ItemType getItemType() { return itemType; }
    public void setItemType(ItemType itemType) { this.itemType = itemType; }
    public String getItemId() { return itemId; }
    public void setItemId(String itemId) { this.itemId = itemId; }
    public String getPaymentProvider() { return paymentProvider; }
    public void setPaymentProvider(String paymentProvider) { this.paymentProvider = paymentProvider; }
    public String getProviderOrderId() { return providerOrderId; }
    public void setProviderOrderId(String providerOrderId) { this.providerOrderId = providerOrderId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public OrderStatus getStatus() { return status; }
    public void setStatus(OrderStatus status) { this.status = status; }
    public String getPaymentUrl() { return paymentUrl; }
    public void setPaymentUrl(String paymentUrl) { this.paymentUrl = paymentUrl; }
    public String getQrCodeUrl() { return qrCodeUrl; }
    public void setQrCodeUrl(String qrCodeUrl) { this.qrCodeUrl = qrCodeUrl; }
    public String getAppToAppToken() { return appToAppToken; }
    public void setAppToAppToken(String appToAppToken) { this.appToAppToken = appToAppToken; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Order order = (Order) o;
        return Objects.equals(id, order.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
