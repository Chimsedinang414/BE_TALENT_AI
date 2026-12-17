package com.searchjob.chat.application.support;

import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.model.ChatMessage;

import java.util.regex.Pattern;

/**
 * Validates and sanitizes user-provided text and client identifiers to prevent XSS and control-char injection.
 */
public final class MessageContentSanitizer {

    private static final int MAX_CLIENT_MESSAGE_ID_LENGTH = 64;
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]");
    private static final Pattern SCRIPT_OR_HTML_TAG = Pattern.compile("<\\s*/?\\s*(script|iframe|object|embed|svg|img|style|link|meta)[^>]*>",
            Pattern.CASE_INSENSITIVE);

    private MessageContentSanitizer() {
    }

    public static String sanitizeMessageContent(String rawContent) {
        if (rawContent == null) {
            throw new ChatDomainException(ChatErrorCode.VALIDATION_FAILED, "Nội dung tin nhắn không được để trống");
        }
        String cleaned = CONTROL_CHARS.matcher(rawContent).replaceAll("");
        cleaned = SCRIPT_OR_HTML_TAG.matcher(cleaned).replaceAll("").trim();
        if (cleaned.isEmpty()) {
            throw new ChatDomainException(ChatErrorCode.VALIDATION_FAILED, "Nội dung tin nhắn không được để trống");
        }
        if (cleaned.length() > ChatMessage.MAX_CONTENT_LENGTH) {
            throw new ChatDomainException(ChatErrorCode.MESSAGE_TOO_LONG,
                    "Tin nhắn vượt quá giới hạn " + ChatMessage.MAX_CONTENT_LENGTH + " ký tự");
        }
        return cleaned;
    }

    public static String validateClientMessageId(String clientMessageId) {
        if (clientMessageId == null || clientMessageId.isBlank()) {
            throw new ChatDomainException(ChatErrorCode.VALIDATION_FAILED, "Thiếu mã định danh clientMessageId");
        }
        String trimmed = clientMessageId.trim();
        if (trimmed.startsWith("bulk:")) {
            throw new ChatDomainException(ChatErrorCode.VALIDATION_FAILED, "Mã tin nhắn dành riêng cho hệ thống");
        }
        if (trimmed.length() > MAX_CLIENT_MESSAGE_ID_LENGTH) {
            throw new ChatDomainException(ChatErrorCode.VALIDATION_FAILED, "clientMessageId tối đa 64 ký tự");
        }
        return trimmed;
    }

    public static String sanitizeReportNote(String rawDescription) {
        if (rawDescription == null) {
            throw new ChatDomainException(ChatErrorCode.VALIDATION_FAILED, "Mô tả báo cáo không được để trống");
        }
        String cleaned = CONTROL_CHARS.matcher(rawDescription).replaceAll("");
        cleaned = SCRIPT_OR_HTML_TAG.matcher(cleaned).replaceAll("").trim();
        if (cleaned.length() < 10 || cleaned.length() > 2000) {
            throw new ChatDomainException(ChatErrorCode.VALIDATION_FAILED, "Mô tả báo cáo cần từ 10 đến 2000 ký tự");
        }
        return cleaned;
    }
}
