package com.searchjob.payment.domain.model;

import java.time.Instant;

/** Pure domain audit record for incoming payment provider webhook callbacks. */
public class WebhookAuditLog {

    private Long id;
    private String provider;
    private String headers;
    private String payload;
    private boolean signatureValid;
    private String ipAddress;
    private Instant receivedAt;

    public WebhookAuditLog() {
    }

    public WebhookAuditLog(String provider, String headers, String payload,
                           boolean signatureValid, String ipAddress) {
        this.provider = provider;
        this.headers = headers;
        this.payload = payload;
        this.signatureValid = signatureValid;
        this.ipAddress = ipAddress;
        this.receivedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getHeaders() { return headers; }
    public void setHeaders(String headers) { this.headers = headers; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
    public boolean isSignatureValid() { return signatureValid; }
    public void setSignatureValid(boolean signatureValid) { this.signatureValid = signatureValid; }
    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    public Instant getReceivedAt() { return receivedAt; }
    public void setReceivedAt(Instant receivedAt) { this.receivedAt = receivedAt; }
}
