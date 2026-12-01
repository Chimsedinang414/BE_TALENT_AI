package com.searchjob.company.adapter.out.storage;

import com.cloudinary.Cloudinary;
import com.searchjob.company.application.model.UploadFile;
import com.searchjob.company.application.port.out.DocumentStorage;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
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
        String publicId = folderPrefix + "/companies/" + companyId + "/documents/" + UUID.randomUUID();
        try {
            Map<?, ?> result = cloudinary.uploader().upload(file.getBytes(), Map.of(
                    "resource_type", "auto", "public_id", publicId, "overwrite", false));
            Object secureUrl = result.get("secure_url");
            if (!(secureUrl instanceof String url) || !url.startsWith("https://")) {
                throw new IllegalStateException("Storage did not return a secure file URL");
            }
            return url;
        } catch (Exception failure) {
            log.warn("Company document storage failed: {}", failure.getClass().getSimpleName());
            throw new CompanyException(FailureType.SERVICE_UNAVAILABLE, "FILE_STORAGE_UNAVAILABLE",
                    "Không thể lưu tài liệu. Vui lòng thử lại sau.");
        }
    }
}
