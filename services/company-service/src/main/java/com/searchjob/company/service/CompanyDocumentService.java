package com.searchjob.company.service;

import com.cloudinary.Cloudinary;
import com.searchjob.company.dto.request.DocumentDecisionRequest;
import com.searchjob.company.dto.response.CompanyDocumentResponse;
import com.searchjob.company.entity.*;
import com.searchjob.company.exception.CompanyException;
import com.searchjob.company.repository.CompanyDocumentRepository;
import com.searchjob.company.repository.CompanyRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class CompanyDocumentService {

    private static final Logger log = LoggerFactory.getLogger(CompanyDocumentService.class);
    private static final long MAX_FILE_SIZE = 10L * 1024L * 1024L; // 10MB
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/png",
            "image/webp"
    );

    private final CompanyRepository companyRepository;
    private final CompanyDocumentRepository documentRepository;
    private final AuditLogService auditLogService;
    private final Cloudinary cloudinary;
    private final String folderPrefix;

    @Autowired
    public CompanyDocumentService(
            CompanyRepository companyRepository,
            CompanyDocumentRepository documentRepository,
            AuditLogService auditLogService,
            Cloudinary cloudinary,
            @Value("${cloudinary.folder-prefix:searchjob}") String folderPrefix) {
        this.companyRepository = companyRepository;
        this.documentRepository = documentRepository;
        this.auditLogService = auditLogService;
        this.cloudinary = cloudinary;
        this.folderPrefix = folderPrefix;
    }

    @Transactional
    public CompanyDocumentResponse uploadDocument(
            UUID userId,
            CompanyDocumentType type,
            MultipartFile file,
            HttpServletRequest servletRequest) {

        if (file == null || file.isEmpty()) {
            throw new CompanyException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn tệp tải lên");
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new CompanyException(HttpStatus.BAD_REQUEST, "FILE_TOO_LARGE", "Kích thước tệp vượt quá giới hạn 10MB");
        }

        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_MIME_TYPES.contains(contentType.toLowerCase())) {
            throw new CompanyException(HttpStatus.BAD_REQUEST, "INVALID_FILE_TYPE",
                    "Định dạng tệp không được hỗ trợ. Chỉ chấp nhận PDF, JPEG, PNG, WEBP");
        }

        Company company = companyRepository.findByUserId(userId)
                .orElseThrow(() -> new CompanyException(HttpStatus.NOT_FOUND, "COMPANY_NOT_FOUND", "Chưa tạo hồ sơ doanh nghiệp"));

        String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document";
        String publicId = folderPrefix + "/companies/" + company.getId() + "/documents/" + UUID.randomUUID();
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
            Object secureUrl = uploadResult.get("secure_url");
            if (!(secureUrl instanceof String url) || !url.startsWith("https://")) {
                throw new IllegalStateException("Storage did not return a secure file URL");
            }
            fileUrl = url;
        } catch (Exception e) {
            log.warn("Company document storage failed: {}", e.getClass().getSimpleName());
            throw new CompanyException(HttpStatus.SERVICE_UNAVAILABLE, "FILE_STORAGE_UNAVAILABLE",
                    "Không thể lưu tài liệu. Vui lòng thử lại sau.");
        }

        CompanyDocument document = new CompanyDocument();
        document.setCompany(company);
        document.setDocumentType(type != null ? type : CompanyDocumentType.BUSINESS_REGISTRATION);
        document.setFileName(originalFilename);
        document.setFileUrl(fileUrl);
        document.setFileSize(file.getSize());
        document.setMimeType(contentType);
        document.setStatus(DocumentVerificationStatus.PENDING);

        CompanyDocument saved = documentRepository.save(document);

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
                .orElseThrow(() -> new CompanyException(HttpStatus.NOT_FOUND, "COMPANY_NOT_FOUND", "Chưa tạo hồ sơ doanh nghiệp"));
        return documentRepository.findByCompanyIdOrderByUploadedAtDesc(company.getId())
                .stream().map(this::toResponse).toList();
    }

    public List<CompanyDocumentResponse> getCompanyDocumentsForAdmin(UUID companyId) {
        return documentRepository.findByCompanyIdOrderByUploadedAtDesc(companyId)
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public void deleteDocument(UUID userId, UUID documentId, HttpServletRequest servletRequest) {
        Company company = companyRepository.findByUserId(userId)
                .orElseThrow(() -> new CompanyException(HttpStatus.NOT_FOUND, "COMPANY_NOT_FOUND", "Chưa tạo hồ sơ doanh nghiệp"));

        CompanyDocument doc = documentRepository.findByIdAndCompanyId(documentId, company.getId())
                .orElseThrow(() -> new CompanyException(HttpStatus.NOT_FOUND, "DOCUMENT_NOT_FOUND", "Không tìm thấy tài liệu"));

        if (doc.getStatus() == DocumentVerificationStatus.VERIFIED) {
            throw new CompanyException(HttpStatus.BAD_REQUEST, "CANNOT_DELETE_VERIFIED_DOC", "Không thể xóa tài liệu đã được duyệt xác thực");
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

    @Transactional
    public CompanyDocumentResponse decideDocument(
            UUID documentId,
            UUID adminId,
            DocumentDecisionRequest request,
            HttpServletRequest servletRequest) {

        if (request.status() != DocumentVerificationStatus.VERIFIED && request.status() != DocumentVerificationStatus.REJECTED) {
            throw new CompanyException(HttpStatus.BAD_REQUEST, "INVALID_STATUS", "Quyết định phải là VERIFIED hoặc REJECTED");
        }

        CompanyDocument doc = documentRepository.findById(documentId)
                .orElseThrow(() -> new CompanyException(HttpStatus.NOT_FOUND, "DOCUMENT_NOT_FOUND", "Không tìm thấy tài liệu"));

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
