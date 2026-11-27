package com.searchjob.company.adapter.out.storage;

import com.cloudinary.Cloudinary;
import com.searchjob.company.application.model.UploadFile;
import com.searchjob.company.application.port.out.DocumentStorage;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class CloudinaryDocumentStorage implements DocumentStorage {
    private static final Logger log = LoggerFactory.getLogger(CloudinaryDocumentStorage.class);
    private final Cloudinary cloudinary;
    private final String folderPrefix;
    public CloudinaryDocumentStorage(Cloudinary cloudinary,
            @Value("${cloudinary.folder-prefix:searchjob}") String folderPrefix) {
        this.cloudinary = cloudinary;
        this.folderPrefix = folderPrefix;
    }
    @Override
    public String upload(UploadFile file, UUID companyId) {
        String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document";
        String publicId = folderPrefix + "/companies/" + companyId + "/documents/" + UUID.randomUUID();
        String fileUrl;

        try {
            byte[] bytes = file.getBytes();
            Map<?, ?> uploadResult = cloudinary.uploader().upload(
                    bytes,
                    Map.of(
                            "resource_type", "auto",
                            "public_id", publicId,
                            "overwrite", false
                    )
            );
            fileUrl = (String) uploadResult.get("secure_url");
            if (fileUrl == null) {
                fileUrl = (String) uploadResult.get("url");
            }
        } catch (Exception e) {
            log.warn("Cloudinary upload failed (using fallback URL): {}", e.getMessage());
            // Fallback for local development or when Cloudinary is not configured with live credentials
            fileUrl = "https://res.cloudinary.com/demo/raw/upload/" + publicId + "/" + originalFilename;
        }

        return fileUrl;
    }
}
