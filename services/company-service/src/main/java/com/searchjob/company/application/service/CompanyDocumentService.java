package com.searchjob.company.application.service;

import com.searchjob.company.application.dto.request.DocumentDecisionRequest;
import com.searchjob.company.application.dto.response.CompanyDocumentResponse;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.model.UploadFile;
import com.searchjob.company.application.port.in.CompanyDocumentUseCase;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.CompanyDocumentRepository;
import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.application.port.out.DocumentStorage;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.Company;
import com.searchjob.company.domain.model.CompanyDocument;
import com.searchjob.company.domain.model.CompanyDocumentType;
import com.searchjob.company.domain.model.DocumentVerificationStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class CompanyDocumentService implements CompanyDocumentUseCase {

    private static final long MAX_FILE_SIZE = 10L * 1024L * 1024L; // 10MB
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/png",
            "image/webp"
    );

    private final CompanyCommandStore companyRepository;
    private final CompanyDocumentRepository documentRepository;
    private final AuditLogWriter auditLogService;
    private final DocumentStorage storage;

    public CompanyDocumentService(
            CompanyCommandStore companyRepository,
            CompanyDocumentRepository documentRepository,
            AuditLogWriter auditLogService,
            DocumentStorage storage) {
        this.companyRepository = companyRepository;
        this.documentRepository = documentRepository;
        this.auditLogService = auditLogService;
        this.storage = storage;
    }

    public CompanyDocumentResponse uploadDocument(
            UUID userId,
            CompanyDocumentType type,
            UploadFile file,
            RequestContext servletRequest) {

        if (file == null || file.isEmpty()) {
            throw new CompanyException(FailureType.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn tệp tải lên");
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new CompanyException(FailureType.BAD_REQUEST, "FILE_TOO_LARGE", "Kích thước tệp vượt quá giới hạn 10MB");
        }

        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_MIME_TYPES.contains(contentType.toLowerCase())) {
            throw new CompanyException(FailureType.BAD_REQUEST, "INVALID_FILE_TYPE",
                    "Định dạng tệp không được hỗ trợ. Chỉ chấp nhận PDF, JPEG, PNG, WEBP");
        }

        Company company = companyRepository.findByUserId(userId)
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "COMPANY_NOT_FOUND", "Chưa tạo hồ sơ doanh nghiệp"));
        if (company.isSuspended()) {
            throw CompanyService.suspendedForOwner();
        }

        String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document";
        String fileUrl = storage.upload(file, company.getId());

        CompanyDocument document = new CompanyDocument();
        document.setCompany(company);
        document.setDocumentType(type != null ? type : CompanyDocumentType.BUSINESS_REGISTRATION);
        document.setFileName(originalFilename);
        document.setFileUrl(fileUrl);
        document.setFileSize(file.getSize());
        document.setMimeType(contentType);
        document.setStatus(DocumentVerificationStatus.PENDING);

        CompanyDocument saved = documentRepository.save(document);

        if (company.getVerificationStatus() == VerificationStatus.UNVERIFIED
                || company.getVerificationStatus() == VerificationStatus.REJECTED) {
            company.setVerificationStatus(VerificationStatus.PENDING);
            companyRepository.saveAndFlush(company);
        }

        auditLogService.record(
                userId,
                "ROLE_RECRUITER",
                "UPLOAD_DOCUMENT",
                "COMPANY_DOCUMENT",
                saved.getId().toString(),
                "Tải lên hồ sơ xác thực: " + saved.getFileName() + " (" + saved.getDocumentType() + ")",
                null,
                saved.getFileName(),
                servletRequest
        );

        return toResponse(saved);
    }

    public List<CompanyDocumentResponse> getMyDocuments(UUID userId) {
        Company company = companyRepository.findByUserId(userId)
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "COMPANY_NOT_FOUND", "Chưa tạo hồ sơ doanh nghiệp"));
        if (company.isSuspended()) {
            throw CompanyService.suspendedForOwner();
        }
        return documentRepository.findByCompanyIdOrderByUploadedAtDesc(company.getId())
                .stream().map(this::toResponse).toList();
    }

    public List<CompanyDocumentResponse> getCompanyDocumentsForAdmin(UUID companyId) {
        return documentRepository.findByCompanyIdOrderByUploadedAtDesc(companyId)
                .stream().map(this::toResponse).toList();
    }

    public void deleteDocument(UUID userId, UUID documentId, RequestContext servletRequest) {
        Company company = companyRepository.findByUserId(userId)
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "COMPANY_NOT_FOUND", "Chưa tạo hồ sơ doanh nghiệp"));
        if (company.isSuspended()) {
            throw CompanyService.suspendedForOwner();
        }

        CompanyDocument doc = documentRepository.findByIdAndCompanyId(documentId, company.getId())
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "DOCUMENT_NOT_FOUND", "Không tìm thấy tài liệu"));

        if (doc.getStatus() == DocumentVerificationStatus.VERIFIED) {
            throw new CompanyException(FailureType.BAD_REQUEST, "CANNOT_DELETE_VERIFIED_DOC", "Không thể xóa tài liệu đã được duyệt xác thực");
        }

        documentRepository.delete(doc);

        auditLogService.record(
                userId,
                "ROLE_RECRUITER",
                "DELETE_DOCUMENT",
                "COMPANY_DOCUMENT",
                documentId.toString(),
                "Xóa tài liệu hồ sơ: " + doc.getFileName(),
                doc.getFileName(),
                null,
                servletRequest
        );
    }

    public CompanyDocumentResponse decideDocument(
            UUID documentId,
            UUID adminId,
            DocumentDecisionRequest request,
            RequestContext servletRequest) {

        if (request.status() != DocumentVerificationStatus.VERIFIED && request.status() != DocumentVerificationStatus.REJECTED) {
            throw new CompanyException(FailureType.BAD_REQUEST, "INVALID_STATUS", "Quyết định phải là VERIFIED hoặc REJECTED");
        }

        CompanyDocument doc = documentRepository.findById(documentId)
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "DOCUMENT_NOT_FOUND", "Không tìm thấy tài liệu"));

        doc.setStatus(request.status());
        doc.setRejectionReason(request.status() == DocumentVerificationStatus.REJECTED ? request.rejectionReason() : null);
        doc.setVerifiedAt(Instant.now());

        CompanyDocument saved = documentRepository.save(doc);

        auditLogService.record(
                adminId,
                "ROLE_ADMIN",
                "DECIDE_DOCUMENT",
                "COMPANY_DOCUMENT",
                documentId.toString(),
                "Admin xét duyệt tài liệu " + saved.getFileName() + ": " + saved.getStatus(),
                "status=PENDING",
                "status=" + saved.getStatus(),
                servletRequest
        );

        return toResponse(saved);
    }

    private CompanyDocumentResponse toResponse(CompanyDocument doc) {
        return new CompanyDocumentResponse(
                doc.getId(),
                doc.getCompany().getId(),
                doc.getDocumentType(),
                doc.getFileName(),
                doc.getFileUrl(),
                doc.getFileSize(),
                doc.getMimeType(),
                doc.getStatus(),
                doc.getRejectionReason(),
                doc.getUploadedAt(),
                doc.getVerifiedAt()
        );
    }
}
