package com.searchjob.profile.service;

import com.searchjob.profile.entity.Resume;
import com.searchjob.profile.repository.ResumeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ResumeServiceTest {
    private ResumeRepository resumes;
    private S3Client s3;
    private ResumeService service;

    @BeforeEach
    void setUp() {
        resumes = mock(ResumeRepository.class);
        s3 = mock(S3Client.class);
        service = new ResumeService(resumes, s3, "resume-bucket");
    }

    @Test
    void rejectsUnsupportedExtensionBeforeCallingStorage() {
        MockMultipartFile file = new MockMultipartFile("file", "resume.txt", "text/plain", "text".getBytes());

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.upload("user-1", file, null));

        assertEquals(400, exception.getStatusCode().value());
        verifyNoInteractions(s3);
    }

    @Test
    void rejectsContentWhoseSignatureDoesNotMatchPdfExtension() {
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", "application/pdf", "not a pdf".getBytes());

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.upload("user-1", file, null));

        assertEquals(400, exception.getStatusCode().value());
        verifyNoInteractions(s3);
    }

    @Test
    void rejectsFilesLargerThanFiveMegabytes() {
        byte[] bytes = new byte[5 * 1024 * 1024 + 1];
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", "application/pdf", bytes);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.upload("user-1", file, null));

        assertEquals(400, exception.getStatusCode().value());
        verifyNoInteractions(s3);
    }

    @Test
    void uploadsValidPdfAndStoresOwnedResumeMetadata() {
        byte[] pdf = "%PDF-1.7 sample".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "my resume.pdf", "application/pdf", pdf);
        when(resumes.findAllByUserIdOrderByCreatedAtDesc("user-1")).thenReturn(List.of());
        when(resumes.findTopByUserIdAndCvIdOrderByVersionDesc(eq("user-1"), any()))
                .thenReturn(Optional.empty());
        when(resumes.save(any(Resume.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Resume result = service.upload("user-1", file, null);

        assertEquals("user-1", result.userId);
        assertEquals("my_resume.pdf", result.fileName);
        assertEquals("my resume", result.cvTitle);
        assertEquals("PENDING", result.parsingStatus);
        assertEquals(1, result.version);
        assertTrue(result.isDefault);
        assertEquals(pdf.length, result.sizeBytes);
        verify(s3).putObject(any(software.amazon.awssdk.services.s3.model.PutObjectRequest.class), any(software.amazon.awssdk.core.sync.RequestBody.class));
        verify(resumes).save(any(Resume.class));
    }

    @Test
    void cannotReadResumeOwnedByAnotherUser() {
        when(resumes.findByUserIdAndId("user-1", "resume-1")).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.get("user-1", "resume-1"));

        assertEquals(404, exception.getStatusCode().value());
    }
}
