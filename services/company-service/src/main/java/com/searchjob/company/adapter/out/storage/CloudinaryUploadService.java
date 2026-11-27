package com.searchjob.company.adapter.out.storage;

import com.cloudinary.Cloudinary;
import com.searchjob.company.application.model.ImageUploadResult;
import com.searchjob.company.application.model.UploadFile;
import com.searchjob.company.application.port.out.ImageStorage;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class CloudinaryUploadService implements ImageStorage {
    private static final Logger log = LoggerFactory.getLogger(CloudinaryUploadService.class);

    private static final long MAX_BYTES = 5L * 1024L * 1024L;
    private static final long MAX_PIXELS = 25_000_000L;
    private static final List<String> SUPPORTED_FORMATS = List.of("jpg", "jpeg", "png", "webp");

    private final Cloudinary cloudinary;
    private final String folderPrefix;

    public CloudinaryUploadService(
            Cloudinary cloudinary,
            @Value("${cloudinary.folder-prefix:searchjob}") String folderPrefix
    ) {
        this.cloudinary = cloudinary;
        this.folderPrefix = folderPrefix;
    }

    public ImageUploadResult upload(UploadFile file, UUID companyId, String type){
        if (!Set.of("logo","cover").contains(type)) {
            throw new IllegalArgumentException("Invalid image type");
        }

        byte[] bytes = validateAndRead(file);

        String publicId = folderPrefix + "/companies/" + companyId + "/" + type + "/" + UUID.randomUUID();

        try {
            Map<?,?> result = cloudinary.uploader().upload(
                    bytes,
                    Map.of(
                            "resource_type", "image",
                            "public_id", publicId,
                            "overwrite", false,
                            "allowed_formats", SUPPORTED_FORMATS
                    )
            );

            Object returnedId = result.get("public_id");
            Object secureUrl = result.get("secure_url");

            if (!(returnedId instanceof String id) || id.isBlank() || !(secureUrl instanceof String url) || !url.startsWith("https://")) {
                deleteQuietly(publicId);

                throw new CompanyException(
                        FailureType.BAD_GATEWAY,
                        "INVALID_UPLOAD_RESPONSE",
                        "Image storage returned an invalid response"
                );
            }
            return new ImageUploadResult(id, url);
        } catch (CompanyException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            log.warn("Failed to upload image to Cloudinary: {}", ex.getMessage());
            throw new CompanyException(
                    FailureType.BAD_GATEWAY,
                    "IMAGE_UPLOAD_FAILED",
                    "Failed to upload company image"
            );
        }
    }

    public void delete(String publicId) {
        if (publicId == null || publicId.isBlank()) {
            return;
        }

        try {
            Map<?, ?> result = cloudinary.uploader().destroy(
                    publicId,
                    Map.of(
                            "resource_type", "image",
                            "invalidate", true
                    )
            );

            Object status = result.get("result");

            if (!"ok".equals(status) && !"not found".equals(status)) {
                throw new CompanyException(
                        FailureType.BAD_GATEWAY,
                        "IMAGE_DELETE_FAILED",
                        "Could not delete company image"
                );
            }
        } catch (IOException ex) {
            log.warn("Company image deletion failed: {}", publicId, ex);

            throw new CompanyException(
                    FailureType.BAD_GATEWAY,
                    "IMAGE_DELETE_FAILED",
                    "Could not delete company image"
            );
        }
    }

    public void deleteQuietly(String publicId) {
        try {
            delete(publicId);
        } catch (RuntimeException ex) {
            log.warn(
                    "Image cleanup failed; retry cleanup for publicId={}",
                    publicId,
                    ex
            );
        }
    }

    private byte[] validateAndRead(UploadFile file) {
        if (file == null || file.isEmpty()) {
            throw new CompanyException(
                    FailureType.BAD_REQUEST,
                    "FILE_REQUIRED",
                    "Image file is required"
            );
        }

        if (file.getSize() > MAX_BYTES) {
            throw new CompanyException(
                    FailureType.PAYLOAD_TOO_LARGE,
                    "FILE_TOO_LARGE",
                    "Image must not exceed 5 MB"
            );
        }

        try {
            byte[] bytes = file.getBytes();

            try (ImageInputStream input = ImageIO.createImageInputStream(
                    new ByteArrayInputStream(bytes))) {

                if (input == null) {
                    throw invalidImage();
                }

                Iterator<ImageReader> readers = ImageIO.getImageReaders(input);

                if (!readers.hasNext()) {
                    throw invalidImage();
                }

                ImageReader reader = readers.next();

                try {
                    reader.setInput(input, true, true);

                    String format = reader.getFormatName()
                            .toLowerCase(Locale.ROOT);

                    if (!SUPPORTED_FORMATS.contains(format)) {
                        throw invalidImage();
                    }

                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);

                    if (width <= 0 || height <= 0
                            || (long) width * height > MAX_PIXELS) {
                        throw new CompanyException(
                                FailureType.BAD_REQUEST,
                                "INVALID_IMAGE_DIMENSIONS",
                                "Image must not exceed 25 million pixels"
                        );
                    }

                    // Decode to reject files with unreadable image data.
                    if (reader.read(0) == null) {
                        throw invalidImage();
                    }
                } finally {
                    reader.dispose();
                }
            }

            return bytes;

        } catch (IOException ex) {
            throw invalidImage();
        }
    }

    private CompanyException invalidImage() {
        return new CompanyException(
                FailureType.UNSUPPORTED_MEDIA_TYPE,
                "INVALID_IMAGE",
                "File must be a valid PNG, JPEG or WebP image"
        );
    }
}
