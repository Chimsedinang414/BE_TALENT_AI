package com.searchjob.company.application.port.out;

import com.searchjob.company.application.model.ImageUploadResult;
import com.searchjob.company.application.model.UploadFile;
import java.util.UUID;

public interface ImageStorage {
    ImageUploadResult upload(UploadFile file, UUID companyId, String type);
    void deleteQuietly(String publicId);
}
