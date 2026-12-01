package com.searchjob.company.configuration.usecase;

import com.searchjob.company.application.dto.request.DocumentDecisionRequest;
import com.searchjob.company.application.dto.response.CompanyDocumentResponse;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.model.UploadFile;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.CompanyDocumentRepository;
import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.application.port.out.DocumentStorage;
import com.searchjob.company.application.service.CompanyDocumentService;
import com.searchjob.company.domain.model.CompanyDocumentType;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Applies framework policies at the composition boundary; the use case stays framework-free. */
@Service("companyDocumentService")
@Transactional(readOnly = true)
public class SpringCompanyDocumentService extends CompanyDocumentService {
    public SpringCompanyDocumentService(CompanyCommandStore companyRepository,
            CompanyDocumentRepository documentRepository,
            AuditLogWriter auditLogService,
            DocumentStorage storage) {
        super(companyRepository, documentRepository, auditLogService, storage);
    }

    @Override
    @Transactional
    public CompanyDocumentResponse uploadDocument(UUID userId,
            CompanyDocumentType type,
            UploadFile file,
            RequestContext servletRequest) {
        return super.uploadDocument(userId, type, file, servletRequest);
    }

    @Override
    public List<CompanyDocumentResponse> getMyDocuments(UUID userId) {
        return super.getMyDocuments(userId);
    }

    @Override
    public List<CompanyDocumentResponse> getCompanyDocumentsForAdmin(UUID companyId) {
        return super.getCompanyDocumentsForAdmin(companyId);
    }

    @Override
    @Transactional
    public void deleteDocument(UUID userId, UUID documentId, RequestContext servletRequest) {
        super.deleteDocument(userId, documentId, servletRequest);
    }

    @Override
    @Transactional
    public CompanyDocumentResponse decideDocument(UUID documentId,
            UUID adminId,
            DocumentDecisionRequest request,
            RequestContext servletRequest) {
        return super.decideDocument(documentId, adminId, request, servletRequest);
    }
}
