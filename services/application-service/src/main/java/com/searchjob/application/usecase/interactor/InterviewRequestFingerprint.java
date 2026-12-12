package com.searchjob.application.usecase.interactor;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** JDK-only canonical encoding. Record/list toString is ambiguous for user-entered commas. */
final class InterviewRequestFingerprint {
    private InterviewRequestFingerprint() {}
    static String of(Object value) {
        var canonical = new StringBuilder();
        append(value, canonical);
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.toString().getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private static void append(Object value, StringBuilder out) {
        if (value == null) { out.append("N;"); return; }
        if (value instanceof List<?> values) {
            out.append('L').append(values.size()).append(':');
            values.forEach(item -> append(item, out));
        } else if (value instanceof Record) {
            out.append('R'); text(value.getClass().getName(), out);
            for (var field : value.getClass().getRecordComponents()) {
                text(field.getName(), out);
                try { append(field.getAccessor().invoke(value), out); }
                catch (ReflectiveOperationException e) { throw new IllegalStateException("Cannot fingerprint interview request", e); }
            }
        } else {
            out.append('V'); text(value.getClass().getName(), out); text(value.toString(), out);
        }
    }
    private static void text(String value, StringBuilder out) { out.append(value.length()).append(':').append(value); }
}
