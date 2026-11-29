package com.searchjob.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Security and replay-protection configuration properties for incoming payment webhooks. */
@Configuration
@ConfigurationProperties(prefix = "payment.webhook")
public class WebhookSecurityProperties {

    private List<String> allowedIps = new ArrayList<>();
    private long replayWindowSeconds = 0L;
    private long expiryGraceSeconds = 300L;
    private boolean trustProxyHeaders = true;

    public List<String> getAllowedIps() {
        return allowedIps;
    }

    public void setAllowedIps(List<String> allowedIps) {
        this.allowedIps = allowedIps != null ? allowedIps : new ArrayList<>();
    }

    public Set<String> getNormalizedAllowedIps() {
        Set<String> set = new LinkedHashSet<>();
        for (String ip : allowedIps) {
            if (ip != null && !ip.isBlank()) {
                set.add(ip.trim());
            }
        }
        return set;
    }

    public long getReplayWindowSeconds() {
        return replayWindowSeconds;
    }

    public void setReplayWindowSeconds(long replayWindowSeconds) {
        this.replayWindowSeconds = replayWindowSeconds;
    }

    public long getExpiryGraceSeconds() {
        return expiryGraceSeconds;
    }

    public void setExpiryGraceSeconds(long expiryGraceSeconds) {
        this.expiryGraceSeconds = expiryGraceSeconds;
    }

    public boolean isTrustProxyHeaders() {
        return trustProxyHeaders;
    }

    public void setTrustProxyHeaders(boolean trustProxyHeaders) {
        this.trustProxyHeaders = trustProxyHeaders;
    }
}
