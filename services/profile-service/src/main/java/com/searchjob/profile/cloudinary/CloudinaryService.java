package com.searchjob.profile.cloudinary;

import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * Service contract for interacting with Cloudinary media & file storage.
 */
public interface CloudinaryService {

    /**
     * Upload an image file (e.g. avatar, company logo, cover) with automatic optimization.
     *
     * @param file      the multipart file to upload
     * @param subFolder subfolder under the global folder prefix
     * @return upload result metadata
     */
    CloudinaryUploadResult uploadImage(MultipartFile file, String subFolder);

    /**
     * Upload a raw document (e.g. PDF, DOCX) to Cloudinary.
     *
     * @param file      the multipart file to upload
     * @param subFolder subfolder under the global folder prefix
     * @return upload result metadata
     */
    CloudinaryUploadResult uploadRaw(MultipartFile file, String subFolder);

    /**
     * Generic upload method with custom parameters.
     *
     * @param file         the multipart file to upload
     * @param subFolder    subfolder under the global folder prefix
     * @param resourceType Cloudinary resource type ("image", "raw", "auto")
     * @param extraOptions additional Cloudinary upload options (e.g. transformations, tags)
     * @return upload result metadata
     */
    CloudinaryUploadResult upload(MultipartFile file, String subFolder, String resourceType, Map<String, Object> extraOptions);

    /**
     * Delete an asset on Cloudinary by its public ID.
     *
     * @param publicId     the asset public ID
     * @param resourceType the asset resource type ("image", "raw")
     */
    void delete(String publicId, String resourceType);

    /**
     * Build an on-the-fly transformed URL for an image (crop, resize, format).
     *
     * @param publicId public ID of the image
     * @param width    target width
     * @param height   target height
     * @param crop     crop mode (e.g. "fill", "thumb", "scale")
     * @return secure transformed image URL
     */
    String buildTransformedUrl(String publicId, int width, int height, String crop);
}

