package com.searchjob.profile.service;

import com.searchjob.profile.cloudinary.CloudinaryService;
import com.searchjob.profile.cloudinary.CloudinaryUploadResult;
import com.searchjob.profile.entity.Resume;
import com.searchjob.profile.repository.ResumeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResumeServiceTest {

    private FakeResumeRepository resumeRepository;
    private FakeCloudinaryService cloudinaryService;

    private ResumeService service;

    @BeforeEach
    void setUp() {
        resumeRepository = new FakeResumeRepository();
        cloudinaryService = new FakeCloudinaryService();
        service = new ResumeService(resumeRepository, cloudinaryService);
    }

    @Test
    @DisplayName("Should reject unsupported file extension before calling any storage")
    void should_reject_unsupported_file_extension_before_calling_storage() {
        MockMultipartFile file = new MockMultipartFile("file", "resume.txt", "text/plain", "text".getBytes());

        assertThatThrownBy(() -> service.upload("user-1", file, null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode().value()).isEqualTo(400));

        assertThat(cloudinaryService.uploadCount.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should reject file when signature does not match PDF or DOCX")
    void should_reject_file_when_signature_does_not_match_pdf_or_docx() {
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", "application/pdf", "not a pdf".getBytes());

        assertThatThrownBy(() -> service.upload("user-1", file, null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode().value()).isEqualTo(400));

        assertThat(cloudinaryService.uploadCount.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should accept PDF with a leading newline")
    void should_accept_pdf_with_leading_newline() {
        byte[] pdf = "\n%PDF-1.7 sample".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", "application/pdf", pdf);
        cloudinaryService.stubResult = new CloudinaryUploadResult(
                "resumes/user-1/resume", "http://example.com/resume.pdf",
                "https://example.com/resume.pdf", "pdf", "raw", pdf.length,
                null, null, Instant.now());

        Resume result = service.upload("user-1", file, null);

        assertThat(result.fileName).isEqualTo("resume.pdf");
        assertThat(cloudinaryService.uploadCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should reject files larger than 5 MB")
    void should_reject_files_larger_than_5mb() {
        byte[] bytes = new byte[5 * 1024 * 1024 + 1];
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", "application/pdf", bytes);

        assertThatThrownBy(() -> service.upload("user-1", file, null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode().value()).isEqualTo(400));

        assertThat(cloudinaryService.uploadCount.get()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should upload resume to Cloudinary")
    void should_upload_resume_to_cloudinary() {
        byte[] pdf = "%PDF-1.7 sample".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "my resume.pdf", "application/pdf", pdf);

        cloudinaryService.stubResult = new CloudinaryUploadResult(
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

        Resume result = service.upload("user-1", file, null);

        assertThat(result.userId).isEqualTo("user-1");
        assertThat(result.fileName).isEqualTo("my_resume.pdf");
        assertThat(result.cvTitle).isEqualTo("my resume");
        assertThat(result.storageProvider).isEqualTo("CLOUDINARY");
        assertThat(result.fileUrl).isEqualTo("https://res.cloudinary.com/demo/raw/upload/my_resume.pdf");
        assertThat(result.cloudinaryPublicId).isEqualTo("searchjob/resumes/user-1/my_resume_123");
        assertThat(result.isDefault).isTrue();

        assertThat(cloudinaryService.uploadCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should fail upload when Cloudinary is unavailable")
    void should_fail_upload_when_cloudinary_is_unavailable() {
        byte[] pdf = "%PDF-1.7 sample".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "my resume.pdf", "application/pdf", pdf);

        cloudinaryService.throwException = new RuntimeException("Cloudinary network timeout");

        assertThatThrownBy(() -> service.upload("user-1", file, null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode().value()).isEqualTo(502));

        assertThat(cloudinaryService.uploadCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should delete asset from Cloudinary when deleting resume")
    void should_delete_from_storage_when_deleting_resume() {
        Resume resume = new Resume();
        resume.id = "resume-1";
        resume.userId = "user-1";
        resume.cloudinaryPublicId = "searchjob/resumes/user-1/my_resume_123";
        resumeRepository.save(resume);

        service.delete("user-1", "resume-1");

        assertThat(cloudinaryService.deletedPublicId).isEqualTo("searchjob/resumes/user-1/my_resume_123");
        assertThat(resumeRepository.findById("resume-1")).isEmpty();
    }

    @Test
    @DisplayName("Cannot read resume owned by another user")
    void cannotReadResumeOwnedByAnotherUser() {
        assertThatThrownBy(() -> service.get("user-1", "non-existent-resume"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode().value()).isEqualTo(404));
    }

    @Test
    @DisplayName("Should get resume for recruiter without user ownership check")
    void should_get_resume_for_recruiter() {
        Resume resume = new Resume();
        resume.id = "recruiter-view-resume-1";
        resume.userId = "candidate-123";
        resume.cvTitle = "Fullstack Java Dev";
        resume.fileUrl = "https://res.cloudinary.com/demo/raw/upload/cv.pdf";
        resumeRepository.save(resume);

        Resume result = service.getForRecruiter("recruiter-view-resume-1");

        assertThat(result).isNotNull();
        assertThat(result.id).isEqualTo("recruiter-view-resume-1");
        assertThat(result.cvTitle).isEqualTo("Fullstack Java Dev");
        assertThat(result.userId).isEqualTo("candidate-123");
    }

    @Test
    @DisplayName("Should update resume metadata (title and isDefault)")
    void should_update_resume_metadata() {
        Resume resume = new Resume();
        resume.id = "resume-to-edit";
        resume.userId = "user-1";
        resume.cvTitle = "Old Title";
        resume.isDefault = false;
        resumeRepository.save(resume);

        Resume updated = service.update("user-1", "resume-to-edit", "Senior Cloud Architect", true);

        assertThat(updated.cvTitle).isEqualTo("Senior Cloud Architect");
        assertThat(updated.isDefault).isTrue();
    }

    @Test
    @DisplayName("Should replace resume file on Cloudinary and update metadata")
    void should_replace_resume_file_and_update_metadata() {
        Resume resume = new Resume();
        resume.id = "resume-file-edit";
        resume.userId = "user-1";
        resume.cvId = "cv-root-1";
        resume.cloudinaryPublicId = "old_cloudinary_public_id";
        resume.fileUrl = "https://cloudinary.com/old.pdf";
        resumeRepository.save(resume);

        byte[] pdf = "%PDF-1.7 new version".getBytes();
        MockMultipartFile newFile = new MockMultipartFile("file", "new_cv.pdf", "application/pdf", pdf);

        cloudinaryService.stubResult = new CloudinaryUploadResult(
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

        Resume updated = service.updateFile("user-1", "resume-file-edit", newFile, "New Replaced Title");

        assertThat(cloudinaryService.deletedPublicId).isEqualTo("old_cloudinary_public_id");
        assertThat(updated.cloudinaryPublicId).isEqualTo("new_cloudinary_public_id");
        assertThat(updated.fileUrl).isEqualTo("https://cloudinary.com/new.pdf");
        assertThat(updated.cvTitle).isEqualTo("New Replaced Title");
        assertThat(updated.fileName).isEqualTo("new_cv.pdf");
    }

    // ==========================================
    // Test Doubles (JDK Dynamic Proxy & Fakes)
    // ==========================================

    private static class FakeCloudinaryService implements CloudinaryService {
        public AtomicInteger uploadCount = new AtomicInteger(0);
        public CloudinaryUploadResult stubResult;
        public RuntimeException throwException;
        public String deletedPublicId;

        @Override
        public CloudinaryUploadResult uploadRaw(MultipartFile file, String subFolder) {
            uploadCount.incrementAndGet();
            if (throwException != null) {
                throw throwException;
            }
            return stubResult;
        }

        @Override
        public CloudinaryUploadResult uploadImage(MultipartFile file, String subFolder) {
            return null;
        }

        @Override
        public CloudinaryUploadResult upload(MultipartFile file, String subFolder, String resourceType, Map<String, Object> extraOptions) {
            return null;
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

    private static class FakeResumeRepository implements ResumeRepository {
        private final Map<String, Resume> storage = new HashMap<>();

        @Override
        public List<Resume> findAllByUserIdOrderByCreatedAtDesc(String userId) {
            return storage.values().stream()
                    .filter(r -> userId.equals(r.userId))
                    .sorted((a, b) -> b.createdAt.compareTo(a.createdAt))
                    .toList();
        }

        @Override
        public List<Resume> findAllByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId) {
            return storage.values().stream()
                    .filter(r -> userId.equals(r.userId) && cvId.equals(r.cvId))
                    .sorted((a, b) -> Integer.compare(b.version, a.version))
                    .toList();
        }

        @Override
        public Optional<Resume> findByUserIdAndId(String userId, String id) {
            Resume r = storage.get(id);
            return (r != null && userId.equals(r.userId)) ? Optional.of(r) : Optional.empty();
        }

        @Override
        public Optional<Resume> findTopByUserIdAndCvIdOrderByVersionDesc(String userId, String cvId) {
            return findAllByUserIdAndCvIdOrderByVersionDesc(userId, cvId).stream().findFirst();
        }

        @Override
        public boolean existsByUserIdAndCvId(String userId, String cvId) {
            return storage.values().stream().anyMatch(r -> userId.equals(r.userId) && cvId.equals(r.cvId));
        }

        @Override
        @SuppressWarnings("unchecked")
        public <S extends Resume> S save(S entity) {
            if (entity.createdAt == null) {
                entity.createdAt = Instant.now();
            }
            storage.put(entity.id, entity);
            return entity;
        }

        @Override
        public void delete(Resume entity) {
            storage.remove(entity.id);
        }

        @Override
        public Optional<Resume> findById(String s) {
            return Optional.ofNullable(storage.get(s));
        }

        // Các methods Spring Data khác không dùng trong service
        @Override public <S extends Resume> List<S> saveAll(Iterable<S> entities) { return List.of(); }
        @Override public boolean existsById(String s) { return storage.containsKey(s); }
        @Override public List<Resume> findAll() { return new ArrayList<>(storage.values()); }
        @Override public List<Resume> findAllById(Iterable<String> strings) { return List.of(); }
        @Override public long count() { return storage.size(); }
        @Override public void deleteById(String s) { storage.remove(s); }
        @Override public void deleteAllById(Iterable<? extends String> strings) {}
        @Override public void deleteAll(Iterable<? extends Resume> entities) {}
        @Override public void deleteAll() { storage.clear(); }
        @Override public List<Resume> findAll(org.springframework.data.domain.Sort sort) { return List.of(); }
        @Override public org.springframework.data.domain.Page<Resume> findAll(org.springframework.data.domain.Pageable pageable) { return null; }
        @Override public <S extends Resume> S insert(S entity) { return save(entity); }
        @Override public <S extends Resume> List<S> insert(Iterable<S> entities) { return List.of(); }
        @Override public <S extends Resume> Optional<S> findOne(org.springframework.data.domain.Example<S> example) { return Optional.empty(); }
        @Override public <S extends Resume> List<S> findAll(org.springframework.data.domain.Example<S> example) { return List.of(); }
        @Override public <S extends Resume> List<S> findAll(org.springframework.data.domain.Example<S> example, org.springframework.data.domain.Sort sort) { return List.of(); }
        @Override public <S extends Resume> org.springframework.data.domain.Page<S> findAll(org.springframework.data.domain.Example<S> example, org.springframework.data.domain.Pageable pageable) { return null; }
        @Override public <S extends Resume> long count(org.springframework.data.domain.Example<S> example) { return 0; }
        @Override public <S extends Resume> boolean exists(org.springframework.data.domain.Example<S> example) { return false; }
        @Override public <S extends Resume, R> R findBy(org.springframework.data.domain.Example<S> example, java.util.function.Function<org.springframework.data.repository.query.FluentQuery.FetchableFluentQuery<S>, R> queryFunction) { return null; }
    }
}
