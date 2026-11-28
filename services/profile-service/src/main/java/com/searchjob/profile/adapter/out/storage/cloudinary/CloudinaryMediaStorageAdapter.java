package com.searchjob.profile.adapter.out.storage.cloudinary;

import com.cloudinary.Cloudinary;
import com.cloudinary.Transformation;
import com.cloudinary.utils.ObjectUtils;
import com.searchjob.profile.application.port.out.MediaStoragePort;
import com.searchjob.profile.domain.exception.InvalidProfileInputException;
import com.searchjob.profile.domain.exception.MediaStorageException;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.MediaUploadResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Outbound Cloudinary storage adapter implementing {@link MediaStoragePort}.
 */
@Component
public class CloudinaryMediaStorageAdapter implements MediaStoragePort {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryMediaStorageAdapter.class);

    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    private static final long MAX_DOCUMENT_SIZE = 10L * 1024 * 1024;

    private static final Set<String> ALLOWED_IMAGE_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp", "gif");
    private static final Set<String> ALLOWED_IMAGE_MIME_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp", "image/gif"
    );

    private final Cloudinary cloudinary;
    private final String folderPrefix;

    public CloudinaryMediaStorageAdapter(
            Cloudinary cloudinary,
            @Value("${cloudinary.folder-prefix:searchjob}") String folderPrefix) {
        this.cloudinary = cloudinary;
        this.folderPrefix = folderPrefix;
    }

    @Override
    public MediaUploadResult uploadImage(FilePayload file, String subFolder) {
        validateImageFile(file);

        Map<String, Object> options = new HashMap<>();
        options.put("quality", "auto");
        options.put("fetch_format", "auto");

        return upload(file, subFolder, "image", options);
    }

    @Override
    public MediaUploadResult uploadRaw(FilePayload file, String subFolder) {
        validateRawFile(file);
        return upload(file, subFolder, "raw", Collections.emptyMap());
    }

    public MediaUploadResult upload(FilePayload file, String subFolder, String resourceType,
                                    Map<String, Object> extraOptions) {
        if (file == null || file.isEmpty()) {
            throw new InvalidProfileInputException("File is required and cannot be empty");
        }

        String targetFolder = resolveFolder(subFolder);
        Map<String, Object> params = new HashMap<>(extraOptions);
        params.put("folder", targetFolder);
        params.put("resource_type", resourceType != null ? resourceType : "auto");
        params.put("use_filename", true);
        params.put("unique_filename", true);

        log.info("[Cloudinary] Uploading file '{}' (size: {} bytes, resourceType: {}) to folder '{}'",
                file.originalFilename(), file.sizeBytes(), resourceType, targetFolder);

        try {
            Map<?, ?> uploadResult = cloudinary.uploader().upload(file.content(), params);

            String publicId = (String) uploadResult.get("public_id");
            String url = (String) uploadResult.get("url");
            String secureUrl = (String) uploadResult.get("secure_url");
            if (publicId == null || publicId.isBlank() || secureUrl == null || secureUrl.isBlank()) {
                throw new MediaStorageException("Cloudinary returned an incomplete upload result", true);
            }
            String format = (String) uploadResult.get("format");
            String resType = (String) uploadResult.get("resource_type");
            long bytes = uploadResult.get("bytes") instanceof Number n ? n.longValue() : file.sizeBytes();
            Integer width = uploadResult.get("width") instanceof Number n ? n.intValue() : null;
            Integer height = uploadResult.get("height") instanceof Number n ? n.intValue() : null;

            log.info("[Cloudinary] Upload successful! public_id: {}, secure_url: {}", publicId, secureUrl);

            return new MediaUploadResult(
                    publicId,
                    url,
                    secureUrl,
                    format,
                    resType,
                    bytes,
                    width,
                    height,
                    Instant.now()
            );
        } catch (IOException ex) {
            log.error("[Cloudinary] Failed to upload file to Cloudinary: {}", ex.getMessage(), ex);
            throw new MediaStorageException("Failed to upload file to cloud storage: " + ex.getMessage(), false, ex);
        }
    }

    @Override
    public void delete(String publicId, String resourceType) {
        if (publicId == null || publicId.isBlank()) {
            log.warn("[Cloudinary] Skipping deletion: publicId is null or empty");
            return;
        }

        try {
            Map<String, Object> params = ObjectUtils.asMap(
                    "resource_type", resourceType != null ? resourceType : "image"
            );
            log.info("[Cloudinary] Deleting asset public_id: '{}', resource_type: '{}'", publicId, resourceType);
            Map<?, ?> result = cloudinary.uploader().destroy(publicId, params);
            log.info("[Cloudinary] Delete result for '{}': {}", publicId, result);
        } catch (IOException ex) {
            log.error("[Cloudinary] Failed to delete asset with public_id '{}': {}", publicId, ex.getMessage(), ex);
            throw new MediaStorageException("Failed to delete file from cloud storage", false, ex);
        }
    }

    @Override
    public String buildTransformedUrl(String publicId, int width, int height, String crop) {
        if (publicId == null || publicId.isBlank()) {
            return null;
        }
        String cropMode = (crop != null && !crop.isBlank()) ? crop : "fill";
        return cloudinary.url()
                .transformation(new Transformation().width(width).height(height).crop(cropMode)
                        .quality("auto").fetchFormat("auto"))
                .secure(true)
                .generate(publicId);
    }

    @Override
    public String buildSignedRawUrl(String publicId, long ttlSeconds) {
        if (publicId == null || publicId.isBlank()) {
            return null;
        }
        long effectiveTtl = ttlSeconds > 0 ? ttlSeconds : 300L;
        long expiresAt = Instant.now().getEpochSecond() + effectiveTtl;
        try {
            String format = getFileExtension(publicId);
            Map<String, Object> options = new HashMap<>();
            options.put("resource_type", "raw");
            options.put("type", "upload");
            options.put("expires_at", expiresAt);
            return cloudinary.privateDownload(publicId, format.isBlank() ? null : format, options);
        } catch (Exception ex) {
            log.warn("[Cloudinary] Failed to generate privateDownload URL for '{}', falling back to signed URL: {}",
                    publicId, ex.getMessage());
            return cloudinary.url()
                    .resourceType("raw")
                    .type("upload")
                    .secure(true)
                    .signed(true)
                    .generate(publicId);
        }
    }

    private void validateImageFile(FilePayload file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidProfileInputException("Image file is required");
        }
        if (file.sizeBytes() > MAX_IMAGE_SIZE) {
            throw new InvalidProfileInputException("Image file size must not exceed 5 MB");
        }

        String extension = getFileExtension(file.originalFilename());
        if (!ALLOWED_IMAGE_EXTENSIONS.contains(extension.toLowerCase())) {
            throw new InvalidProfileInputException(
                    "Unsupported image format. Allowed formats: " + ALLOWED_IMAGE_EXTENSIONS);
        }

        String contentType = file.contentType();
        if (contentType != null && !ALLOWED_IMAGE_MIME_TYPES.contains(contentType.toLowerCase())) {
            throw new InvalidProfileInputException("Invalid image MIME type: " + contentType);
        }
    }

    private void validateRawFile(FilePayload file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidProfileInputException("Document file is required");
        }
        if (file.sizeBytes() > MAX_DOCUMENT_SIZE) {
            throw new InvalidProfileInputException("Document file size must not exceed 10 MB");
        }
    }

    private String resolveFolder(String subFolder) {
        if (subFolder == null || subFolder.isBlank()) {
            return folderPrefix;
        }
        String cleanSub = subFolder.strip().replaceAll("^/+|/+$", "");
        return folderPrefix + "/" + cleanSub;
    }

    private String getFileExtension(String filename) {
        if (filename == null || !filename.contains(".")) {
            return "";
        }
        return filename.substring(filename.lastIndexOf('.') + 1);
    }
}
