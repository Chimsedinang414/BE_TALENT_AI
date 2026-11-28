package com.searchjob.company.application.port.out;

import com.searchjob.company.application.model.UploadFile;
import java.util.UUID;

public interface DocumentStorage {
    String upload(UploadFile file, UUID companyId);
}
