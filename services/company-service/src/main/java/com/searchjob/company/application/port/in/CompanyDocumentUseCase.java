package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.request.DocumentDecisionRequest;
import com.searchjob.company.application.dto.response.CompanyDocumentResponse;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.model.UploadFile;
import com.searchjob.company.domain.model.CompanyDocumentType;
import java.util.List;
import java.util.UUID;

public interface CompanyDocumentUseCase {
    CompanyDocumentResponse uploadDocument(UUID userId,
            CompanyDocumentType type,
            UploadFile file,
            RequestContext servletRequest);
    List<CompanyDocumentResponse> getMyDocuments(UUID userId);
    List<CompanyDocumentResponse> getCompanyDocumentsForAdmin(UUID companyId);
    void deleteDocument(UUID userId, UUID documentId, RequestContext servletRequest);
    CompanyDocumentResponse decideDocument(UUID documentId,
            UUID adminId,
            DocumentDecisionRequest request,
            RequestContext servletRequest);
}
