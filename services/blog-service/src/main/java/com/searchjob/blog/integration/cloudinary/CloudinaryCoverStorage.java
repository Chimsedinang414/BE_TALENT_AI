package com.searchjob.blog.integration.cloudinary;

import com.cloudinary.Cloudinary;
import com.searchjob.blog.exception.BlogException;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CloudinaryCoverStorage {
    private static final Logger log = LoggerFactory.getLogger(CloudinaryCoverStorage.class);

    private final Cloudinary cloudinary;
    private final String folder;

    CloudinaryCoverStorage(@Value("${blog.cloudinary.cloud-name}") String cloudName,
            @Value("${blog.cloudinary.api-key}") String apiKey, @Value("${blog.cloudinary.api-secret}") String apiSecret,
            @Value("${blog.cloudinary.folder}") String folder) {
        this.folder = folder;
        cloudinary = cloudName.isBlank() || apiKey.isBlank() || apiSecret.isBlank() ? null
                : new Cloudinary(Map.of("cloud_name", cloudName, "api_key", apiKey, "api_secret", apiSecret,
                        "secure", true));
    }

    public UploadedCover upload(byte[] bytes, String format, String id) {
        if (cloudinary == null) {
            throw BlogException.upstreamFailure("MEDIA_UNAVAILABLE", "Cover image storage is not configured.");
        }
        try {
            Map<?, ?> result = cloudinary.uploader().upload(bytes, Map.of(
                    "resource_type", "image",
                    "public_id", folder + "/" + id,
                    "asset_folder", folder,
                    "overwrite", false,
                    "allowed_formats", List.of(format),
                    "connect_timeout", 5000,
                    "read_timeout", 20000));
            if (!(result.get("public_id") instanceof String publicId)
                    || !(result.get("secure_url") instanceof String secureUrl) || !secureUrl.startsWith("https://")
                    || !(result.get("width") instanceof Number width)
                    || !(result.get("height") instanceof Number height)) {
                throw new IOException("Incomplete Cloudinary image metadata");
            }
            return new UploadedCover(publicId, secureUrl, width.intValue(), height.intValue());
        } catch (IOException | RuntimeException uploadFailed) {
            log.warn("Cloudinary cover upload failed for asset {} ({})", id,
                    uploadFailed.getClass().getSimpleName());
            throw BlogException.upstreamFailure("MEDIA_UPLOAD_FAILED", "Could not upload the cover image.");
        }
    }

    public record UploadedCover(String publicId, String secureUrl, int width, int height) {}
}
