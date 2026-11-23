package com.searchjob.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "payment.zalopay")
public class ZaloPayProperties {

    private String appId = "";
    private String key1 = "";
    private String key2 = "";
    private String appUser = "talentai";
    private String baseUrl = "https://sb-openapi.zalopay.vn";
    private String callbackUrl = "";

    public String getAppId() { return appId; }
    public void setAppId(String appId) { this.appId = appId; }
    public String getKey1() { return key1; }
    public void setKey1(String key1) { this.key1 = key1; }
    public String getKey2() { return key2; }
    public void setKey2(String key2) { this.key2 = key2; }
    public String getAppUser() { return appUser; }
    public void setAppUser(String appUser) { this.appUser = appUser; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    public String getCallbackUrl() { return callbackUrl; }
    public void setCallbackUrl(String callbackUrl) { this.callbackUrl = callbackUrl; }
}
