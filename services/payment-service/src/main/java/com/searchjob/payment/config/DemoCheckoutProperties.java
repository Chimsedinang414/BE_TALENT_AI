package com.searchjob.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Configuration properties for the opt-in QR demo checkout simulator. */
@Configuration
@ConfigurationProperties(prefix = "payment.demo-checkout")
public class DemoCheckoutProperties {

    private boolean enabled = false;
    private String publicBaseUrl = "http://localhost:8000";
    private String qrImageBaseUrl = "https://api.qrserver.com/v1/create-qr-code/?size=320x320&data=";
    private String signingSecret = "";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getPublicBaseUrl() {
        return publicBaseUrl;
    }

    public void setPublicBaseUrl(String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl;
    }

    public String getQrImageBaseUrl() {
        return qrImageBaseUrl;
    }

    public void setQrImageBaseUrl(String qrImageBaseUrl) {
        this.qrImageBaseUrl = qrImageBaseUrl;
    }

    public String getSigningSecret() {
        return signingSecret;
    }

    public void setSigningSecret(String signingSecret) {
        this.signingSecret = signingSecret;
    }
}
