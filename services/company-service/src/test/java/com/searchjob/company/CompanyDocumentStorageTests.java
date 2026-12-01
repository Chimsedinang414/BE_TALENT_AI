package com.searchjob.company;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.searchjob.company.domain.model.Company;
import com.searchjob.company.domain.model.CompanyDocument;
import com.searchjob.company.domain.model.CompanyDocumentType;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.application.port.out.CompanyDocumentRepository;
import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.service.CompanyDocumentService;
import com.searchjob.company.adapter.out.storage.CloudinaryDocumentStorage;
import com.searchjob.company.application.model.UploadFile;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.domain.exception.FailureType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CompanyDocumentStorageTests {
    private final CompanyCommandStore companies = mock(CompanyCommandStore.class);
    private final CompanyDocumentRepository documents = mock(CompanyDocumentRepository.class);
    private final AuditLogWriter audit = mock(AuditLogWriter.class);
    private final Cloudinary storage = mock(Cloudinary.class);
    private final Uploader uploader = mock(Uploader.class);
    private final UUID userId = UUID.randomUUID();
    private final UploadFile file = mock(UploadFile.class);

    private CompanyDocumentService service() throws IOException {
        when(file.getContentType()).thenReturn("image/png");
        when(file.getOriginalFilename()).thenReturn("integration.png");
        when(file.getSize()).thenReturn(3L);
        when(file.getBytes()).thenReturn(new byte[] {1, 2, 3});
        var company = new Company();
        company.setId(UUID.randomUUID());
        when(companies.findByUserId(userId)).thenReturn(Optional.of(company));
        when(storage.uploader()).thenReturn(uploader);
        return new CompanyDocumentService(companies, documents, audit, new CloudinaryDocumentStorage(storage, "integration"));
    }

    @Test void storageFailureDoesNotSaveAFakeDocumentOrAuditSuccess() throws Exception {
        var service = service();
        when(uploader.upload(any(byte[].class), anyMap())).thenThrow(new IOException("provider unavailable"));
        var failure = assertThrows(CompanyException.class, () -> service.uploadDocument(userId,
                CompanyDocumentType.OTHER, file, new RequestContext("127.0.0.1", "unit-test")));
        assertEquals(FailureType.SERVICE_UNAVAILABLE, failure.getStatus());
        assertEquals("FILE_STORAGE_UNAVAILABLE", failure.getCode());
        verifyNoInteractions(documents, audit);
    }

    @Test void missingSecureUrlDoesNotSaveAFakeDocument() throws Exception {
        var service = service();
        when(uploader.upload(any(byte[].class), anyMap())).thenReturn(Map.of("url", "http://example.test/file"));
        assertThrows(CompanyException.class, () -> service.uploadDocument(userId,
                CompanyDocumentType.OTHER, file, new RequestContext("127.0.0.1", "unit-test")));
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
        var result = service.uploadDocument(userId, CompanyDocumentType.OTHER, file, new RequestContext("127.0.0.1", "unit-test"));
        assertEquals(url, result.fileUrl());
        verify(documents).save(argThat(document -> document.getFileUrl().equals(url)));
    }
}
