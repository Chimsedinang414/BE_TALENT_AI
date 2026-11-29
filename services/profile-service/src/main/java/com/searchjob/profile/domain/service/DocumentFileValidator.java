package com.searchjob.profile.domain.service;

import com.searchjob.profile.domain.exception.InvalidProfileInputException;
import com.searchjob.profile.domain.model.FilePayload;

import java.util.Locale;

/**
 * Pure Java domain validator for binary resume and certificate uploads (size, extension, magic signature).
 */
public final class DocumentFileValidator {

    public static final long MAX_DOCUMENT_SIZE_BYTES = 5L * 1024 * 1024;
    private static final int PDF_SIGNATURE_SCAN_LIMIT = 1024;

    private DocumentFileValidator() {
    }

    public static String validateAndDetectResumeContentType(FilePayload file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidProfileInputException("CV file is required");
        }
        if (file.sizeBytes() > MAX_DOCUMENT_SIZE_BYTES) {
            throw new InvalidProfileInputException("CV file must not exceed 5 MB");
        }
        String sanitized = sanitizeFileName(file.originalFilename(), "resume");
        String lower = sanitized.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".pdf") && !lower.endsWith(".docx")) {
            throw new InvalidProfileInputException("Only PDF and DOCX files are supported");
        }

        byte[] bytes = file.content();
        boolean isPdf = lower.endsWith(".pdf") && hasPdfSignatureWithLeadingWhitespace(bytes);
        boolean isDocx = lower.endsWith(".docx") && startsWith(bytes, 0, 'P', 'K');
        if (!isPdf && !isDocx) {
            throw new InvalidProfileInputException("File content does not match PDF or DOCX format");
        }
        return isPdf
                ? "application/pdf"
                : "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    }

    public static String validateAndDetectCertificateContentType(FilePayload file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidProfileInputException("Certificate attachment is required");
        }
        if (file.sizeBytes() > MAX_DOCUMENT_SIZE_BYTES) {
            throw new InvalidProfileInputException("Certificate attachment must not exceed 5 MB");
        }
        String sanitized = sanitizeFileName(file.originalFilename(), "certificate");
        String lower = sanitized.toLowerCase(Locale.ROOT);

        String contentType;
        if (lower.endsWith(".pdf")) {
            contentType = "application/pdf";
        } else if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            contentType = "image/jpeg";
        } else if (lower.endsWith(".png")) {
            contentType = "image/png";
        } else if (lower.endsWith(".webp")) {
            contentType = "image/webp";
        } else if (lower.endsWith(".gif")) {
            contentType = "image/gif";
        } else {
            throw new InvalidProfileInputException("Only PDF, JPEG, PNG, WEBP and GIF files are supported");
        }

        byte[] bytes = file.content();
        boolean valid = switch (contentType) {
            case "application/pdf" -> startsWith(bytes, 0, 0x25, 0x50, 0x44, 0x46);
            case "image/jpeg" -> startsWith(bytes, 0, 0xff, 0xd8, 0xff);
            case "image/png" -> startsWith(bytes, 0, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a);
            case "image/webp" -> bytes.length >= 12
                    && startsWith(bytes, 0, 0x52, 0x49, 0x46, 0x46)
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
            case "image/gif" -> bytes.length >= 6
                    && startsWith(bytes, 0, 0x47, 0x49, 0x46, 0x38)
                    && (bytes[4] == '7' || bytes[4] == '9') && bytes[5] == 'a';
            default -> false;
        };
        if (!valid) {
            throw new InvalidProfileInputException("File content does not match its extension");
        }
        return contentType;
    }

    public static String sanitizeFileName(String original, String fallback) {
        if (original == null || original.isBlank()) {
            return fallback;
        }
        String base = original.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        return base.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static boolean hasPdfSignatureWithLeadingWhitespace(byte[] bytes) {
        if (bytes == null) {
            return false;
        }
        int scanLimit = Math.min(bytes.length, PDF_SIGNATURE_SCAN_LIMIT);
        int offset = 0;
        while (offset < scanLimit && isPdfWhitespace(bytes[offset])) {
            offset++;
        }
        return startsWith(bytes, offset, '%', 'P', 'D', 'F');
    }

    private static boolean isPdfWhitespace(byte b) {
        return b == ' ' || b == '\t' || b == '\n' || b == '\r' || b == '\f';
    }

    private static boolean startsWith(byte[] bytes, int offset, int... signature) {
        if (bytes == null || bytes.length - offset < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((bytes[offset + i] & 0xff) != signature[i]) {
                return false;
            }
        }
        return true;
    }
}
