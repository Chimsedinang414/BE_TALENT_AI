package com.searchjob.payment.gateway.payos;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

public final class PayOSSignatureUtils {

    private static final String HMAC_SHA256 = "HmacSHA256";

    private PayOSSignatureUtils() {
    }

    public static String createPaymentRequestDataString(long amount, String cancelUrl,
                                                        String description, long orderCode,
                                                        String returnUrl) {
        return "amount=" + amount
                + "&cancelUrl=" + cancelUrl
                + "&description=" + description
                + "&orderCode=" + orderCode
                + "&returnUrl=" + returnUrl;
    }

    public static String createWebhookDataString(Map<String, Object> dataMap) {
        if (dataMap == null || dataMap.isEmpty()) {
            return "";
        }
        TreeMap<String, Object> sortedMap = new TreeMap<>(dataMap);
        return sortedMap.entrySet().stream()
                .filter(entry -> entry.getValue() != null && !entry.getValue().toString().isEmpty())
                .map(entry -> entry.getKey() + "=" + entry.getValue().toString())
                .collect(Collectors.joining("&"));
    }

    public static String calculateHmacSha256(String data, String key) {
        if (data == null || key == null) {
            throw new IllegalArgumentException("Data and key must not be null");
        }
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            SecretKeySpec secretKeySpec = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HMAC_SHA256);
            mac.init(secretKeySpec);
            byte[] rawHmac = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(rawHmac.length * 2);
            for (byte b : rawHmac) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Failed to calculate HMAC SHA256", e);
        }
    }

    public static boolean verifyWebhookSignature(Map<String, Object> dataMap, String signature, String checksumKey) {
        if (signature == null || checksumKey == null || checksumKey.isBlank()) {
            return false;
        }
        String dataString = createWebhookDataString(dataMap);
        String calculatedSignature = calculateHmacSha256(dataString, checksumKey);
        return java.security.MessageDigest.isEqual(
                calculatedSignature.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII),
                signature.trim().toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII)
        );
    }
}

