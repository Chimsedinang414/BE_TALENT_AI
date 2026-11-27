package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.model.UploadFile;
import java.util.UUID;

public interface CompanyImageUseCase {
    CompanyResponse uploadLogo(UUID userId, UploadFile file);
    CompanyResponse uploadCover(UUID userId, UploadFile file);
}
