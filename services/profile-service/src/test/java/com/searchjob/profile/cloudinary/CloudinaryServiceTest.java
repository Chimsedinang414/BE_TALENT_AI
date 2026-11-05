package com.searchjob.profile.cloudinary;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.cloudinary.strategies.AbstractUploaderStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CloudinaryServiceTest {

    private FakeCloudinary fakeCloudinary;
    private FakeUploader fakeUploader;
    private CloudinaryServiceImpl cloudinaryService;

    @BeforeEach
    void setUp() {
        Map<String, Object> config = Map.of(
                "cloud_name", "test-cloud",
                "api_key", "test-key",
                "api_secret", "test-secret"
        );
        fakeCloudinary = new FakeCloudinary(config);
        fakeUploader = new FakeUploader(fakeCloudinary);
        fakeCloudinary.setUploader(fakeUploader);

        cloudinaryService = new CloudinaryServiceImpl(fakeCloudinary, "searchjob");
    }

    @Test
    @DisplayName("Should upload image successfully when valid image file provided")
    void should_upload_image_successfully_when_valid_image_file_provided() {
        // Arrange
        MockMultipartFile file = new MockMultipartFile(
                "file", "avatar.jpg", "image/jpeg", "fake-image-bytes".getBytes()
        );
        fakeUploader.uploadResult = Map.of(
                "public_id", "searchjob/avatars/user-1/avatar_123",
                "url", "http://res.cloudinary.com/test-cloud/image/upload/v1/avatar.jpg",
                "secure_url", "https://res.cloudinary.com/test-cloud/image/upload/v1/avatar.jpg",
                "format", "jpg",
                "resource_type", "image",
                "bytes", 1024L,
                "width", 400,
                "height", 400
        );

        // Act
        CloudinaryUploadResult result = cloudinaryService.uploadImage(file, "avatars/user-1");

        // Assert
        assertThat(result).isNotNull();
        assertThat(result.publicId()).isEqualTo("searchjob/avatars/user-1/avatar_123");
        assertThat(result.secureUrl()).isEqualTo("https://res.cloudinary.com/test-cloud/image/upload/v1/avatar.jpg");
        assertThat(result.format()).isEqualTo("jpg");
        assertThat(result.resourceType()).isEqualTo("image");
        assertThat(result.bytes()).isEqualTo(1024L);
        assertThat(result.width()).isEqualTo(400);
        assertThat(result.height()).isEqualTo(400);
        assertThat(fakeUploader.lastUploadedBytes).isEqualTo("fake-image-bytes".getBytes());
        assertThat(fakeUploader.lastUploadOptions).containsEntry("folder", "searchjob/avatars/user-1");
    }

    @Test
    @DisplayName("Should throw BAD_REQUEST when image file is empty")
    void should_throw_bad_request_when_image_file_is_empty() {
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "avatar.png", "image/png", new byte[0]
        );

        assertThatThrownBy(() -> cloudinaryService.uploadImage(emptyFile, "avatars"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Image file is required");
    }

    @Test
    @DisplayName("Should throw BAD_REQUEST when image file exceeds 5MB")
    void should_throw_bad_request_when_image_file_exceeds_max_size() {
        byte[] largeBytes = new byte[6 * 1024 * 1024];
        MockMultipartFile largeFile = new MockMultipartFile(
                "file", "large.png", "image/png", largeBytes
        );

        assertThatThrownBy(() -> cloudinaryService.uploadImage(largeFile, "avatars"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Image file size must not exceed 5 MB");
    }

    @Test
    @DisplayName("Should throw BAD_REQUEST when unsupported image format")
    void should_throw_bad_request_when_unsupported_image_extension() {
        MockMultipartFile exeFile = new MockMultipartFile(
                "file", "malware.exe", "application/octet-stream", "bad content".getBytes()
        );

        assertThatThrownBy(() -> cloudinaryService.uploadImage(exeFile, "avatars"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Unsupported image format");
    }

    @Test
    @DisplayName("Should upload raw document successfully when valid PDF provided")
    void should_upload_raw_document_successfully_when_valid_pdf_provided() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "resume.pdf", "application/pdf", "pdf bytes".getBytes()
        );
        fakeUploader.uploadResult = Map.of(
                "public_id", "searchjob/resumes/user-1/resume_abc",
                "url", "http://res.cloudinary.com/test-cloud/raw/upload/resume.pdf",
                "secure_url", "https://res.cloudinary.com/test-cloud/raw/upload/resume.pdf",
                "format", "pdf",
                "resource_type", "raw",
                "bytes", 2048L
        );

        CloudinaryUploadResult result = cloudinaryService.uploadRaw(file, "resumes/user-1");

        assertThat(result).isNotNull();
        assertThat(result.publicId()).isEqualTo("searchjob/resumes/user-1/resume_abc");
        assertThat(result.resourceType()).isEqualTo("raw");
        assertThat(result.secureUrl()).isEqualTo("https://res.cloudinary.com/test-cloud/raw/upload/resume.pdf");
    }

    @Test
    @DisplayName("Should reject an incomplete successful upload response")
    void should_reject_incomplete_upload_response() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "avatar.jpg", "image/jpeg", "fake-image-bytes".getBytes());
        fakeUploader.uploadResult = Map.of("format", "jpg", "resource_type", "image");

        assertThatThrownBy(() -> cloudinaryService.uploadImage(file, "avatars/user-1"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode().value()).isEqualTo(502));
    }

    @Test
    @DisplayName("Should throw BAD_REQUEST when raw document exceeds 10MB")
    void should_throw_bad_request_when_raw_document_exceeds_max_size() {
        byte[] oversizedBytes = new byte[11 * 1024 * 1024];
        MockMultipartFile oversizedFile = new MockMultipartFile(
                "file", "huge_doc.pdf", "application/pdf", oversizedBytes
        );

        assertThatThrownBy(() -> cloudinaryService.uploadRaw(oversizedFile, "documents"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Document file size must not exceed 10 MB");
    }

    @Test
    @DisplayName("Should delete asset successfully when valid publicId provided")
    void should_delete_asset_successfully_when_valid_public_id_provided() {
        String publicId = "searchjob/avatars/user-1/avatar_123";

        cloudinaryService.delete(publicId, "image");

        assertThat(fakeUploader.lastDestroyedPublicId).isEqualTo(publicId);
        assertThat(fakeUploader.lastDestroyOptions).containsEntry("resource_type", "image");
    }

    @Test
    @DisplayName("Should skip deletion when publicId is blank")
    void should_skip_deletion_when_public_id_is_blank() {
        cloudinaryService.delete("   ", "image");

        assertThat(fakeUploader.lastDestroyedPublicId).isNull();
    }

    @Test
    @DisplayName("Should generate transformed URL correctly")
    void should_generate_transformed_url_correctly() {
        String publicId = "searchjob/avatars/user-1/avatar_123";

        String url = cloudinaryService.buildTransformedUrl(publicId, 200, 200, "thumb");

        assertThat(url).isNotNull();
        assertThat(url).contains("c_thumb", "w_200", "h_200", publicId);
    }

    // ==========================================
    // Test Doubles (Fakes)
    // ==========================================

    private static class FakeCloudinary extends Cloudinary {
        private Uploader uploader;

        public FakeCloudinary(Map<?, ?> config) {
            super(config);
        }

        public void setUploader(Uploader uploader) {
            this.uploader = uploader;
        }

        @Override
        public Uploader uploader() {
            return uploader;
        }
    }

    private static class FakeUploader extends Uploader {
        public Map<String, Object> uploadResult = new HashMap<>();
        public byte[] lastUploadedBytes;
        public Map<String, Object> lastUploadOptions = new HashMap<>();
        public String lastDestroyedPublicId;
        public Map<String, Object> lastDestroyOptions = new HashMap<>();

        public FakeUploader(Cloudinary cloudinary) {
            super(cloudinary, new com.cloudinary.http44.UploaderStrategy());
        }

        @Override
        @SuppressWarnings({"rawtypes", "unchecked"})
        public Map upload(Object file, Map options) throws IOException {
            if (file instanceof byte[] bytes) {
                this.lastUploadedBytes = bytes;
            }
            this.lastUploadOptions = new HashMap<>(options);
            return uploadResult;
        }

        @Override
        @SuppressWarnings({"rawtypes", "unchecked"})
        public Map destroy(String publicId, Map options) throws IOException {
            this.lastDestroyedPublicId = publicId;
            this.lastDestroyOptions = new HashMap<>(options);
            return Map.of("result", "ok");
        }
    }
}
