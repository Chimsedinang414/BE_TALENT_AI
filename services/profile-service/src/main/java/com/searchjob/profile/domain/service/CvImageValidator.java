package com.searchjob.profile.domain.service;

import com.searchjob.profile.domain.exception.CvAssetInvalidException;
import com.searchjob.profile.domain.model.FilePayload;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/**
 * Pure Java validator for uploaded CV avatar images (size, magic signature, decode integrity, dimensions).
 */
public final class CvImageValidator {

    public static final long MAX_IMAGE_SIZE_BYTES = 2L * 1024 * 1024;
    public static final long MAX_TOTAL_PIXELS = 16_000_000L;

    private CvImageValidator() {
    }

    /**
     * Validates an uploaded image file and returns its detected MIME type and pixel dimensions.
     */
    public static ValidatedImage validate(FilePayload file) {
        if (file == null || file.isEmpty()) {
            throw new CvAssetInvalidException("Avatar image file is required");
        }
        byte[] bytes = file.content();
        if (bytes.length > MAX_IMAGE_SIZE_BYTES || file.sizeBytes() > MAX_IMAGE_SIZE_BYTES) {
            throw new CvAssetInvalidException("Avatar image must not exceed 2 MiB");
        }

        String mimeType = detectMagicMimeType(bytes);
        if (mimeType == null) {
            throw new CvAssetInvalidException("Only JPEG, PNG, and WebP images are supported");
        }

        Dimensions dimensions = decodeAndVerifyDimensions(bytes, mimeType);
        if (dimensions.width() <= 0 || dimensions.height() <= 0) {
            throw new CvAssetInvalidException("Image dimensions must be positive");
        }
        if ((long) dimensions.width() * dimensions.height() > MAX_TOTAL_PIXELS) {
            throw new CvAssetInvalidException("Image pixel count exceeds 16,000,000 pixels");
        }

        return new ValidatedImage(mimeType, dimensions.width(), dimensions.height(), bytes.length);
    }

    private static String detectMagicMimeType(byte[] bytes) {
        if (startsWith(bytes, 0, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (startsWith(bytes, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        if (bytes.length >= 12
                && startsWith(bytes, 0, 'R', 'I', 'F', 'F')
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private static Dimensions decodeAndVerifyDimensions(byte[] bytes, String mimeType) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image != null) {
                return new Dimensions(image.getWidth(), image.getHeight());
            }
            if ("image/webp".equals(mimeType) && !ImageIO.getImageReadersByMIMEType("image/webp").hasNext()) {
                return parseWebpHeaderDimensions(bytes);
            }
            throw new CvAssetInvalidException("Corrupt or unreadable image file");
        } catch (IOException | RuntimeException ex) {
            if (ex instanceof CvAssetInvalidException invalidEx) {
                throw invalidEx;
            }
            throw new CvAssetInvalidException("Corrupt or unreadable image file", ex);
        }
    }

    /**
     * Parses VP8/VP8L/VP8X WebP RIFF headers when the JVM lacks a native WebP ImageIO plugin.
     */
    private static Dimensions parseWebpHeaderDimensions(byte[] bytes) {
        if (bytes.length < 30) {
            throw new CvAssetInvalidException("Corrupt WebP image file");
        }
        long riffPayloadSize = readUint32LE(bytes, 4);
        if (riffPayloadSize < 22 || riffPayloadSize > bytes.length - 8L) {
            throw new CvAssetInvalidException("Corrupt WebP RIFF container");
        }
        String chunkType = new String(bytes, 12, 4, java.nio.charset.StandardCharsets.US_ASCII);
        long chunkSize = readUint32LE(bytes, 16);
        if (chunkSize == 0 || 20L + chunkSize > bytes.length) {
            throw new CvAssetInvalidException("Corrupt WebP chunk header");
        }
        return switch (chunkType) {
            case "VP8 " -> {
                if (bytes.length < 30
                        || (bytes[23] & 0xFF) != 0x9D
                        || (bytes[24] & 0xFF) != 0x01
                        || (bytes[25] & 0xFF) != 0x2A) {
                    throw new CvAssetInvalidException("Corrupt VP8 WebP frame");
                }
                int width = readUint16LE(bytes, 26) & 0x3FFF;
                int height = readUint16LE(bytes, 28) & 0x3FFF;
                yield new Dimensions(width, height);
            }
            case "VP8L" -> {
                if (bytes.length < 25 || (bytes[20] & 0xFF) != 0x2F) {
                    throw new CvAssetInvalidException("Corrupt VP8L WebP header");
                }
                long bits = readUint32LE(bytes, 21);
                int width = (int) (bits & 0x3FFF) + 1;
                int height = (int) ((bits >> 14) & 0x3FFF) + 1;
                yield new Dimensions(width, height);
            }
            case "VP8X" -> {
                if (bytes.length < 30 || chunkSize < 10) {
                    throw new CvAssetInvalidException("Corrupt VP8X WebP header");
                }
                int width = readUint24LE(bytes, 24) + 1;
                int height = readUint24LE(bytes, 27) + 1;
                yield new Dimensions(width, height);
            }
            default -> throw new CvAssetInvalidException("Unsupported or corrupt WebP chunk: " + chunkType);
        };
    }

    private static int readUint16LE(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8);
    }

    private static int readUint24LE(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF)
                | ((bytes[offset + 1] & 0xFF) << 8)
                | ((bytes[offset + 2] & 0xFF) << 16);
    }

    private static long readUint32LE(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFFL)
                | ((bytes[offset + 1] & 0xFFL) << 8)
                | ((bytes[offset + 2] & 0xFFL) << 16)
                | ((bytes[offset + 3] & 0xFFL) << 24);
    }

    private static boolean startsWith(byte[] bytes, int offset, int... signature) {
        if (bytes == null || bytes.length - offset < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((bytes[offset + i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private record Dimensions(int width, int height) {
    }

    /**
     * Validated image metadata produced by {@link CvImageValidator}.
     */
    public record ValidatedImage(String mimeType, int width, int height, long sizeBytes) {
    }
}
