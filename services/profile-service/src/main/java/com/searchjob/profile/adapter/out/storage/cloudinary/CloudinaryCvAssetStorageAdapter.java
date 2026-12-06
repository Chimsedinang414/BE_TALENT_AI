package com.searchjob.profile.adapter.out.storage.cloudinary;

import com.cloudinary.Cloudinary;
import com.searchjob.profile.application.port.out.CvAssetStoragePort;
import com.searchjob.profile.domain.exception.CvServiceUnavailableException;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.cv.CvMediaData;
import com.searchjob.profile.domain.model.cv.CvStoredAssetUpload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Outbound Cloudinary storage adapter implementing {@link CvAssetStoragePort} for private CV images.
 */
@Component
public class CloudinaryCvAssetStorageAdapter implements CvAssetStoragePort {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryCvAssetStorageAdapter.class);

    private static final String STORAGE_PROVIDER = "CLOUDINARY";
    private static final String RESOURCE_TYPE_IMAGE = "image";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private final Cloudinary cloudinary;
    private final String folderPrefix;
    private final HttpClient httpClient;

    @Autowired
    public CloudinaryCvAssetStorageAdapter(
            Cloudinary cloudinary,
            @Value("${cloudinary.folder-prefix:searchjob}") String folderPrefix) {
        this(cloudinary, folderPrefix, HttpClient.newBuilder()
                .connectTimeout(REQUEST_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build());
    }

    CloudinaryCvAssetStorageAdapter(
            Cloudinary cloudinary,
            String folderPrefix,
            HttpClient httpClient) {
        this.cloudinary = cloudinary;
        this.folderPrefix = normalizeFolderSegment(folderPrefix, "searchjob");
        this.httpClient = httpClient;
    }

    @Override
    public CvStoredAssetUpload uploadOriginalImage(FilePayload file, String ownerId, String assetId) {
        ensureConfigured();
        if (file == null || file.isEmpty()) {
            throw new CvServiceUnavailableException("Cannot upload empty CV asset payload");
        }
        if (isBlank(ownerId)) {
            throw new CvServiceUnavailableException("Owner ID is required for CV asset upload");
        }

        String folder = resolveFolder(ownerId);
        Map<String, Object> params = new HashMap<>();
        params.put("folder", folder);
        params.put("resource_type", RESOURCE_TYPE_IMAGE);
        params.put("use_filename", true);
        params.put("unique_filename", true);
        if (!isBlank(assetId)) {
            params.put("public_id", assetId.strip());
        }

        try {
            Map<?, ?> uploadResult = cloudinary.uploader().upload(file.content(), params);
            if (uploadResult == null) {
                throw new CvServiceUnavailableException("Cloudinary returned null upload response");
            }
            String publicId = asNonBlankString(uploadResult.get("public_id"));
            if (publicId == null) {
                throw new CvServiceUnavailableException("Cloudinary upload response missing public_id");
            }
            String resourceType = asNonBlankString(uploadResult.get("resource_type"));
            if (resourceType == null) {
                resourceType = RESOURCE_TYPE_IMAGE;
            }
            String format = asNonBlankString(uploadResult.get("format"));
            String mimeType = resolveMimeType(format, file.contentType());
            int width = uploadResult.get("width") instanceof Number n ? n.intValue() : 0;
            int height = uploadResult.get("height") instanceof Number n ? n.intValue() : 0;
            long sizeBytes = uploadResult.get("bytes") instanceof Number n ? n.longValue() : file.sizeBytes();

            log.info("[CloudinaryCV] Uploaded original CV image public_id={}, ownerId={}", publicId, ownerId);
            return new CvStoredAssetUpload(
                    STORAGE_PROVIDER,
                    publicId,
                    resourceType,
                    mimeType,
                    width,
                    height,
                    sizeBytes
            );
        } catch (IOException ex) {
            log.error("[CloudinaryCV] IO failure uploading CV asset for ownerId={}: {}", ownerId, ex.getMessage(), ex);
            throw new CvServiceUnavailableException("Failed to upload CV asset to Cloudinary", ex);
        } catch (RuntimeException ex) {
            if (ex instanceof CvServiceUnavailableException unavailable) {
                throw unavailable;
            }
            log.error("[CloudinaryCV] Unexpected failure uploading CV asset for ownerId={}: {}", ownerId, ex.getMessage(), ex);
            throw new CvServiceUnavailableException("Failed to upload CV asset to Cloudinary", ex);
        }
    }

    @Override
    public CvMediaData downloadBytes(String storageKey, String resourceType) {
        ensureConfigured();
        if (isBlank(storageKey)) {
            throw new CvServiceUnavailableException("CV asset storageKey is missing");
        }
        String effectiveResourceType = isBlank(resourceType) ? RESOURCE_TYPE_IMAGE : resourceType.strip();

        try {
            String signedUrl = cloudinary.url()
                    .resourceType(effectiveResourceType)
                    .secure(true)
                    .signed(true)
                    .generate(storageKey);
            if (isBlank(signedUrl)) {
                throw new CvServiceUnavailableException("Failed to generate Cloudinary download URL");
            }

            HttpRequest request = HttpRequest.newBuilder(URI.create(signedUrl))
                    .timeout(REQUEST_TIMEOUT)
                    .GET()
                    .build();
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                throw new CvServiceUnavailableException(
                        "Cloudinary returned HTTP " + response.statusCode() + " when fetching CV media");
            }
            byte[] body = response.body();
            if (body == null || body.length == 0) {
                throw new CvServiceUnavailableException("Cloudinary returned empty body for CV media");
            }

            String headerContentType = response.headers().firstValue("Content-Type").orElse(null);
            String mimeType = resolveDownloadMimeType(headerContentType, storageKey);
            return new CvMediaData(body, mimeType);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new CvServiceUnavailableException("Interrupted while downloading CV media from Cloudinary", ex);
        } catch (IOException | IllegalArgumentException ex) {
            throw new CvServiceUnavailableException("Failed to download CV media from Cloudinary", ex);
        } catch (RuntimeException ex) {
            if (ex instanceof CvServiceUnavailableException unavailable) {
                throw unavailable;
            }
            throw new CvServiceUnavailableException("Failed to download CV media from Cloudinary", ex);
        }
    }

    private void ensureConfigured() {
        if (cloudinary == null
                || cloudinary.config == null
                || isBlank(cloudinary.config.cloudName)
                || isBlank(cloudinary.config.apiKey)
                || isBlank(cloudinary.config.apiSecret)) {
            throw new CvServiceUnavailableException("Cloudinary credentials are not configured");
        }
    }

    private String resolveFolder(String ownerId) {
        String safeOwner = normalizeFolderSegment(ownerId, "unknown");
        return folderPrefix + "/cv-assets/" + safeOwner;
    }

    private static String normalizeFolderSegment(String segment, String fallback) {
        if (isBlank(segment)) {
            return fallback;
        }
        String cleaned = segment.strip().replaceAll("^/+|/+$", "");
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    private static String resolveMimeType(String format, String fallbackContentType) {
        String fromFormat = mimeTypeFromExtension(format);
        if (fromFormat != null) {
            return fromFormat;
        }
        String normalizedFallback = normalizeMimeType(fallbackContentType);
        return normalizedFallback != null ? normalizedFallback : "application/octet-stream";
    }

    private static String resolveDownloadMimeType(String headerContentType, String storageKey) {
        String normalized = normalizeMimeType(headerContentType);
        if (normalized != null && !"application/octet-stream".equals(normalized)) {
            return normalized;
        }
        String ext = extractExtension(storageKey);
        String fromKey = mimeTypeFromExtension(ext);
        if (fromKey != null) {
            return fromKey;
        }
        return normalized != null ? normalized : "application/octet-stream";
    }

    private static String mimeTypeFromExtension(String ext) {
        if (isBlank(ext)) {
            return null;
        }
        return switch (ext.strip().toLowerCase(Locale.ROOT)) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            case "gif" -> "image/gif";
            default -> null;
        };
    }

    private static String extractExtension(String key) {
        if (isBlank(key)) {
            return null;
        }
        int lastSlash = key.lastIndexOf('/');
        String filename = lastSlash >= 0 ? key.substring(lastSlash + 1) : key;
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return null;
        }
        return filename.substring(dot + 1);
    }

    private static String normalizeMimeType(String contentType) {
        if (isBlank(contentType)) {
            return null;
        }
        int semicolon = contentType.indexOf(';');
        String base = semicolon >= 0 ? contentType.substring(0, semicolon) : contentType;
        String normalized = base.strip().toLowerCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }

    private static String asNonBlankString(Object value) {
        if (value instanceof String s && !s.isBlank()) {
            return s.strip();
        }
        return null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
