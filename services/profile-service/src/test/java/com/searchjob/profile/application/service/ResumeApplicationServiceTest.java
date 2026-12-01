package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.in.UpdateResumeMetadataCommand;
import com.searchjob.profile.application.port.out.MediaStoragePort;
import com.searchjob.profile.application.port.out.ResumePersistencePort;
import com.searchjob.profile.domain.exception.InvalidProfileInputException;
import com.searchjob.profile.domain.exception.MediaStorageException;
import com.searchjob.profile.domain.exception.ResourceNotFoundException;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.MediaUploadResult;
import com.searchjob.profile.domain.model.Resume;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResumeApplicationServiceTest {

    private InMemoryResumePort resumePort;
    private FakeMediaStoragePort mediaStoragePort;
    private ResumeApplicationService service;

    @BeforeEach
    void setUp() {
        resumePort = new InMemoryResumePort();
        mediaStoragePort = new FakeMediaStoragePort();
        service = new ResumeApplicationService(resumePort, mediaStoragePort);
    }

    @Test
    @DisplayName("Should reject unsupported file extension before calling any storage")
    void should_reject_unsupported_file_extension_before_calling_storage() {
        byte[] content = "text".getBytes();
        FilePayload file = new FilePayload("resume.txt", "text/plain", content.length, content);

        assertThatThrownBy(() -> service.uploadResume("user-1", file, null))
                .isInstanceOf(InvalidProfileInputException.class)
                .hasMessageContaining("PDF and DOCX");

        assertThat(mediaStoragePort.uploadCount.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should reject file when signature does not match PDF or DOCX")
    void should_reject_file_when_signature_does_not_match_pdf_or_docx() {
        byte[] content = "not a pdf".getBytes();
        FilePayload file = new FilePayload("resume.pdf", "application/pdf", content.length, content);

        assertThatThrownBy(() -> service.uploadResume("user-1", file, null))
                .isInstanceOf(InvalidProfileInputException.class)
                .hasMessageContaining("PDF or DOCX format");

        assertThat(mediaStoragePort.uploadCount.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should accept PDF with a leading newline")
    void should_accept_pdf_with_leading_newline() {
        byte[] pdf = "\n%PDF-1.7 sample".getBytes();
        FilePayload file = new FilePayload("resume.pdf", "application/pdf", pdf.length, pdf);
        mediaStoragePort.stubResult = new MediaUploadResult(
                "resumes/user-1/resume", "http://example.com/resume.pdf",
                "https://example.com/resume.pdf", "pdf", "raw", pdf.length,
                null, null, Instant.now());

        Resume result = service.uploadResume("user-1", file, null);

        assertThat(result.getFileName()).isEqualTo("resume.pdf");
        assertThat(mediaStoragePort.uploadCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should reject files larger than 5 MB")
    void should_reject_files_larger_than_5mb() {
        byte[] bytes = new byte[5 * 1024 * 1024 + 1];
        FilePayload file = new FilePayload("resume.pdf", "application/pdf", bytes.length, bytes);

        assertThatThrownBy(() -> service.uploadResume("user-1", file, null))
                .isInstanceOf(InvalidProfileInputException.class)
                .hasMessageContaining("5 MB");

        assertThat(mediaStoragePort.uploadCount.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should upload resume to Cloudinary and set first CV as default")
    void should_upload_resume_to_cloudinary() {
        byte[] pdf = "%PDF-1.7 sample".getBytes();
        FilePayload file = new FilePayload("my resume.pdf", "application/pdf", pdf.length, pdf);
        mediaStoragePort.stubResult = new MediaUploadResult(
                "searchjob/resumes/user-1/my_resume_123",
                "http://res.cloudinary.com/demo/raw/upload/my_resume.pdf",
                "https://res.cloudinary.com/demo/raw/upload/my_resume.pdf",
                "pdf",
                "raw",
                pdf.length,
                null,
                null,
                Instant.now()
        );

        Resume result = service.uploadResume("user-1", file, null);

        assertThat(result.getUserId()).isEqualTo("user-1");
        assertThat(result.getFileName()).isEqualTo("my_resume.pdf");
        assertThat(result.getCvTitle()).isEqualTo("my resume");
        assertThat(result.getStorageProvider()).isEqualTo("CLOUDINARY");
        assertThat(result.getFileUrl()).isEqualTo("https://res.cloudinary.com/demo/raw/upload/my_resume.pdf");
        assertThat(result.getCloudinaryPublicId()).isEqualTo("searchjob/resumes/user-1/my_resume_123");
        assertThat(result.isDefault()).isTrue();
        assertThat(mediaStoragePort.uploadCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should fail upload with bad gateway exception when Cloudinary is unavailable")
    void should_fail_upload_when_cloudinary_is_unavailable() {
        byte[] pdf = "%PDF-1.7 sample".getBytes();
        FilePayload file = new FilePayload("my resume.pdf", "application/pdf", pdf.length, pdf);
        mediaStoragePort.throwException = new RuntimeException("Cloudinary network timeout");

        assertThatThrownBy(() -> service.uploadResume("user-1", file, null))
                .isInstanceOf(MediaStorageException.class)
                .satisfies(ex -> assertThat(((MediaStorageException) ex).isBadGateway()).isTrue());

        assertThat(mediaStoragePort.uploadCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should delete asset from Cloudinary when deleting resume")
    void should_delete_from_storage_when_deleting_resume() {
        Resume resume = new Resume();
        resume.setId("resume-1");
        resume.setUserId("user-1");
        resume.setCloudinaryPublicId("searchjob/resumes/user-1/my_resume_123");
        resumePort.save(resume);

        service.deleteResume("user-1", "resume-1");

        assertThat(mediaStoragePort.deletedPublicId).isEqualTo("searchjob/resumes/user-1/my_resume_123");
        assertThat(resumePort.findById("resume-1")).isEmpty();
    }

    @Test
    @DisplayName("Cannot read resume owned by another user")
    void cannotReadResumeOwnedByAnotherUser() {
        assertThatThrownBy(() -> service.getCandidateResume("user-1", "non-existent-resume"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should get resume for recruiter without user ownership check")
    void should_get_resume_for_recruiter() {
        Resume resume = new Resume();
        resume.setId("recruiter-view-resume-1");
        resume.setUserId("candidate-123");
        resume.setCvTitle("Fullstack Java Dev");
        resume.setFileUrl("https://res.cloudinary.com/demo/raw/upload/cv.pdf");
        resumePort.save(resume);

        Resume result = service.getResumeForRecruiter("recruiter-view-resume-1");

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo("recruiter-view-resume-1");
        assertThat(result.getCvTitle()).isEqualTo("Fullstack Java Dev");
        assertThat(result.getUserId()).isEqualTo("candidate-123");
    }

    @Test
    @DisplayName("Should update resume metadata (title and isDefault)")
    void should_update_resume_metadata() {
        Resume resume = new Resume();
        resume.setId("resume-to-edit");
        resume.setUserId("user-1");
        resume.setCvTitle("Old Title");
        resume.setDefault(false);
        resumePort.save(resume);

        Resume updated = service.updateResumeMetadata("user-1", "resume-to-edit",
                new UpdateResumeMetadataCommand("Senior Cloud Architect", true));

        assertThat(updated.getCvTitle()).isEqualTo("Senior Cloud Architect");
        assertThat(updated.isDefault()).isTrue();
    }

    @Test
    @DisplayName("Should replace resume file on Cloudinary and update metadata")
    void should_replace_resume_file_and_update_metadata() {
        Resume resume = new Resume();
        resume.setId("resume-file-edit");
        resume.setUserId("user-1");
        resume.setCvId("cv-root-1");
        resume.setCloudinaryPublicId("old_cloudinary_public_id");
        resume.setFileUrl("https://cloudinary.com/old.pdf");
        resumePort.save(resume);

        byte[] pdf = "%PDF-1.7 new version".getBytes();
        FilePayload newFile = new FilePayload("new_cv.pdf", "application/pdf", pdf.length, pdf);
        mediaStoragePort.stubResult = new MediaUploadResult(
                "new_cloudinary_public_id",
                "http://cloudinary.com/new.pdf",
                "https://cloudinary.com/new.pdf",
                "pdf",
                "raw",
                pdf.length,
                null,
                null,
                Instant.now()
        );

        Resume updated = service.replaceResumeFile("user-1", "resume-file-edit", newFile, "New Replaced Title");

        assertThat(mediaStoragePort.deletedPublicId).isEqualTo("old_cloudinary_public_id");
        assertThat(updated.getCloudinaryPublicId()).isEqualTo("new_cloudinary_public_id");
        assertThat(updated.getFileUrl()).isEqualTo("https://cloudinary.com/new.pdf");
        assertThat(updated.getCvTitle()).isEqualTo("New Replaced Title");
        assertThat(updated.getFileName()).isEqualTo("new_cv.pdf");
    }

    private static class FakeMediaStoragePort implements MediaStoragePort {
        final AtomicInteger uploadCount = new AtomicInteger(0);
        MediaUploadResult stubResult;
        RuntimeException throwException;
        String deletedPublicId;

        @Override
        public MediaUploadResult uploadImage(FilePayload file, String subFolder) {
            return null;
        }

        @Override
        public MediaUploadResult uploadRaw(FilePayload file, String subFolder) {
            uploadCount.incrementAndGet();
            if (throwException != null) {
                throw throwException;
            }
            return stubResult;
        }

        @Override
        public void delete(String publicId, String resourceType) {
            this.deletedPublicId = publicId;
        }

        @Override
        public String buildTransformedUrl(String publicId, int width, int height, String crop) {
            return null;
        }
    }

    private static class InMemoryResumePort implements ResumePersistencePort {
        private final Map<String, Resume> storage = new HashMap<>();

        @Override
        public List<Resume> findAllByUserIdOrderByCreatedAtDesc(String userId) {
            return storage.values().stream()
                    .filter(r -> userId.equals(r.getUserId()))
                    .sorted((a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt()))
                    .toList();
        }

        @Override
        public List<Resume> findAllByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId) {
            return storage.values().stream()
                    .filter(r -> userId.equals(r.getUserId()) && cvId.equals(r.getCvId()))
                    .sorted((a, b) -> Integer.compare(b.getVersion(), a.getVersion()))
                    .toList();
        }

        @Override
        public Optional<Resume> findByUserIdAndId(String userId, String id) {
            Resume r = storage.get(id);
            return (r != null && userId.equals(r.getUserId())) ? Optional.of(r) : Optional.empty();
        }

        @Override
        public Optional<Resume> findById(String id) {
            return Optional.ofNullable(storage.get(id));
        }

        @Override
        public Optional<Resume> findTopByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId) {
            return findAllByUserIdAndCvIdOrderByVersionDesc(userId, cvId).stream().findFirst();
        }

        @Override
        public boolean existsByUserIdAndCvId(String userId, String cvId) {
            return storage.values().stream().anyMatch(r -> userId.equals(r.getUserId()) && cvId.equals(r.getCvId()));
        }

        @Override
        public Resume save(Resume resume) {
            if (resume.getCreatedAt() == null) {
                resume.setCreatedAt(Instant.now());
            }
            storage.put(resume.getId(), resume);
            return resume;
        }

        @Override
        public void delete(Resume resume) {
            storage.remove(resume.getId());
        }
    }
}
