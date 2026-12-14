package com.searchjob.blog;

import com.cloudinary.Cloudinary;
import com.searchjob.blog.BlogDocuments.Media;
import com.searchjob.blog.BlogViews.CoverImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
class BlogMediaService {
    private static final Logger log = LoggerFactory.getLogger(BlogMediaService.class);
    private static final List<String> FORMATS = List.of("jpg", "png", "webp");
    private static final long MAX_PIXELS = 25_000_000L;

    private final BlogStore store;
    private final Cloudinary cloudinary;
    private final String folder;

    BlogMediaService(BlogStore store, @Value("${blog.cloudinary.cloud-name}") String cloudName,
            @Value("${blog.cloudinary.api-key}") String apiKey, @Value("${blog.cloudinary.api-secret}") String apiSecret,
            @Value("${blog.cloudinary.folder}") String folder) {
        this.store = store;
        this.folder = folder;
        cloudinary = cloudName.isBlank() || apiKey.isBlank() || apiSecret.isBlank() ? null
                : new Cloudinary(Map.of("cloud_name", cloudName, "api_key", apiKey, "api_secret", apiSecret,
                        "secure", true));
    }

    CoverImage upload(MultipartFile file, String actor) {
        if (file.isEmpty()) {
            throw invalidImage();
        }
        byte[] bytes;
        String format;
        try {
            bytes = file.getBytes();
            format = detectFormat(bytes);
        } catch (IOException unreadable) {
            throw invalidImage();
        }
        if (cloudinary == null) {
            throw new BlogException(HttpStatus.BAD_GATEWAY, "MEDIA_UNAVAILABLE",
                    "Cover image storage is not configured.");
        }

        String id = UUID.randomUUID().toString();
        Media media = uploadToCloudinary(bytes, format, id, actor);
        return BlogService.coverImage(store.insert(media));
    }

    private Media uploadToCloudinary(byte[] bytes, String format, String id, String actor) {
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
            return new Media(id, publicId, secureUrl, format, width.intValue(), height.intValue(), actor,
                    Instant.now().truncatedTo(ChronoUnit.MILLIS));
        } catch (IOException | RuntimeException uploadFailed) {
            log.warn("Cloudinary cover upload failed for asset {} ({})", id,
                    uploadFailed.getClass().getSimpleName());
            throw new BlogException(HttpStatus.BAD_GATEWAY, "MEDIA_UPLOAD_FAILED", "Could not upload the cover image.");
        }
    }

    private static String detectFormat(byte[] bytes) throws IOException {
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw invalidImage();
            }
            var reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                String name = reader.getFormatName().toLowerCase(Locale.ROOT);
                String format = "jpeg".equals(name) ? "jpg" : name;
                if (!FORMATS.contains(format)) {
                    throw invalidImage();
                }
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels <= 0 || pixels > MAX_PIXELS) {
                    throw invalidImage();
                }
                return format;
            } finally {
                reader.dispose();
            }
        }
    }

    private static BlogException invalidImage() {
        return BlogException.invalid("Upload a valid JPEG, PNG, or WebP image.");
    }
}
