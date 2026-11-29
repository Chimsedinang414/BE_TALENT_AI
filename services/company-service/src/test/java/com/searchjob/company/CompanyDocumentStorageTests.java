package com.searchjob.company;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.searchjob.company.entity.Company;
import com.searchjob.company.entity.CompanyDocument;
import com.searchjob.company.entity.CompanyDocumentType;
import com.searchjob.company.exception.CompanyException;
import com.searchjob.company.repository.CompanyDocumentRepository;
import com.searchjob.company.repository.CompanyRepository;
import com.searchjob.company.service.AuditLogService;
import com.searchjob.company.service.CompanyDocumentService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CompanyDocumentStorageTests {
    private final CompanyRepository companies = mock(CompanyRepository.class);
    private final CompanyDocumentRepository documents = mock(CompanyDocumentRepository.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final Cloudinary storage = mock(Cloudinary.class);
    private final Uploader uploader = mock(Uploader.class);
    private final UUID userId = UUID.randomUUID();
    private final MockMultipartFile file = new MockMultipartFile("file", "integration.png", "image/png", new byte[] {1, 2, 3});

    private CompanyDocumentService service() {
        var company = new Company();
        company.setId(UUID.randomUUID());
        when(companies.findByUserId(userId)).thenReturn(Optional.of(company));
        when(storage.uploader()).thenReturn(uploader);
        return new CompanyDocumentService(companies, documents, audit, storage, "integration");
    }

    @Test void storageFailureDoesNotSaveAFakeDocumentOrAuditSuccess() throws Exception {
        var service = service();
        when(uploader.upload(any(byte[].class), anyMap())).thenThrow(new IOException("provider unavailable"));
        var failure = assertThrows(CompanyException.class, () -> service.uploadDocument(userId,
                CompanyDocumentType.OTHER, file, new MockHttpServletRequest()));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, failure.getStatus());
        assertEquals("FILE_STORAGE_UNAVAILABLE", failure.getCode());
        verifyNoInteractions(documents, audit);
    }

    @Test void missingSecureUrlDoesNotSaveAFakeDocument() throws Exception {
        var service = service();
        when(uploader.upload(any(byte[].class), anyMap())).thenReturn(Map.of("url", "http://example.test/file"));
        assertThrows(CompanyException.class, () -> service.uploadDocument(userId,
                CompanyDocumentType.OTHER, file, new MockHttpServletRequest()));
        verifyNoInteractions(documents, audit);
    }

    @Test void successfulUploadPersistsTheActualStorageUrl() throws Exception {
        var service = service();
        String url = "https://res.cloudinary.com/test/image/upload/integration.png";
        when(uploader.upload(any(byte[].class), anyMap())).thenReturn(Map.of("secure_url", url));
        when(documents.save(any(CompanyDocument.class))).thenAnswer(invocation -> {
            CompanyDocument document = invocation.getArgument(0);
            document.setId(UUID.randomUUID());
            return document;
        });
        var result = service.uploadDocument(userId, CompanyDocumentType.OTHER, file, new MockHttpServletRequest());
        assertEquals(url, result.fileUrl());
        verify(documents).save(argThat(document -> document.getFileUrl().equals(url)));
    }
}
