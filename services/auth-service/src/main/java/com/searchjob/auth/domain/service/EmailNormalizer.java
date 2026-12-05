package com.searchjob.auth.domain.service;

import java.util.Locale;

/** Pure JDK helpers for canonicalizing and masking email addresses across auth flows and logs. */
public final class EmailNormalizer {

    private EmailNormalizer() {
    }

    /** Returns trimmed, Locale.ROOT lowercased email, or null when input is null or blank. */
    public static String canonicalize(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return null;
        }
        return rawEmail.trim().toLowerCase(Locale.ROOT);
    }

    /** Masks an email address for safe diagnostic logging without exposing full PII. */
    public static String mask(String rawEmail) {
        String canonical = canonicalize(rawEmail);
        if (canonical == null) {
            return "***";
        }
        int atIndex = canonical.indexOf('@');
        if (atIndex <= 0 || atIndex == canonical.length() - 1) {
            return "***";
        }
        String localPart = canonical.substring(0, atIndex);
        String domain = canonical.substring(atIndex + 1);
        String maskedLocal = localPart.length() == 1 ? "*" : localPart.charAt(0) + "***";
        return maskedLocal + "@" + domain;
    }
}
