package com.searchjob.profile.adapter.out.storage.cloudinary;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.searchjob.profile.domain.exception.InvalidProfileInputException;
import com.searchjob.profile.domain.exception.MediaStorageException;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.MediaUploadResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CloudinaryMediaStorageAdapterTest {

    private FakeCloudinary fakeCloudinary;
    private FakeUploader fakeUploader;
    private CloudinaryMediaStorageAdapter storageAdapter;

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

        storageAdapter = new CloudinaryMediaStorageAdapter(fakeCloudinary, "searchjob");
    }

    @Test
    @DisplayName("Should upload image successfully when valid image file provided")
    void should_upload_image_successfully_when_valid_image_file_provided() {
        byte[] content = "fake-image-bytes".getBytes();
        FilePayload file = new FilePayload("avatar.jpg", "image/jpeg", content.length, content);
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

        MediaUploadResult result = storageAdapter.uploadImage(file, "avatars/user-1");

        assertThat(result).isNotNull();
        assertThat(result.publicId()).isEqualTo("searchjob/avatars/user-1/avatar_123");
        assertThat(result.secureUrl()).isEqualTo("https://res.cloudinary.com/test-cloud/image/upload/v1/avatar.jpg");
        assertThat(result.format()).isEqualTo("jpg");
        assertThat(result.resourceType()).isEqualTo("image");
        assertThat(result.bytes()).isEqualTo(1024L);
        assertThat(result.width()).isEqualTo(400);
        assertThat(result.height()).isEqualTo(400);
        assertThat(fakeUploader.lastUploadedBytes).isEqualTo(content);
        assertThat(fakeUploader.lastUploadOptions).containsEntry("folder", "searchjob/avatars/user-1");
        assertThat(fakeUploader.lastUploadOptions).doesNotContainKeys("fetch_format", "quality");
    }

    @Test
    @DisplayName("Should allow extensionless blob upload when image MIME type is valid")
    void should_allow_extensionless_blob_when_mime_type_is_valid() {
        byte[] content = "fake-png-bytes".getBytes();
        FilePayload blob = new FilePayload("blob", "image/png; charset=binary", content.length, content);
        fakeUploader.uploadResult = Map.of(
                "public_id", "searchjob/avatars/user-1/blob_123",
                "url", "http://res.cloudinary.com/test-cloud/image/upload/v1/blob.png",
                "secure_url", "https://res.cloudinary.com/test-cloud/image/upload/v1/blob.png"
        );

        MediaUploadResult result = storageAdapter.uploadImage(blob, "avatars/user-1");

        assertThat(result.secureUrl()).isEqualTo("https://res.cloudinary.com/test-cloud/image/upload/v1/blob.png");
    }

    @Test
    @DisplayName("Should wrap Cloudinary RuntimeException as bad gateway MediaStorageException")
    void should_wrap_runtime_exception_from_cloudinary_as_bad_gateway() {
        byte[] content = "fake-image-bytes".getBytes();
        FilePayload file = new FilePayload("avatar.jpg", "image/jpeg", content.length, content);
        fakeUploader.throwOnUpload = new RuntimeException("Invalid transformation");

        assertThatThrownBy(() -> storageAdapter.uploadImage(file, "avatars/user-1"))
                .isInstanceOf(MediaStorageException.class)
                .satisfies(ex -> assertThat(((MediaStorageException) ex).isBadGateway()).isTrue());
    }

    @Test
    @DisplayName("Should throw validation exception when image file is empty")
    void should_throw_validation_exception_when_image_file_is_empty() {
        FilePayload emptyFile = new FilePayload("avatar.png", "image/png", 0L, new byte[0]);

        assertThatThrownBy(() -> storageAdapter.uploadImage(emptyFile, "avatars"))
                .isInstanceOf(InvalidProfileInputException.class)
                .hasMessageContaining("Image file is required");
    }

    @Test
    @DisplayName("Should throw validation exception when image file exceeds 5MB")
    void should_throw_validation_exception_when_image_file_exceeds_max_size() {
        byte[] largeBytes = new byte[6 * 1024 * 1024];
        FilePayload largeFile = new FilePayload("large.png", "image/png", largeBytes.length, largeBytes);

        assertThatThrownBy(() -> storageAdapter.uploadImage(largeFile, "avatars"))
                .isInstanceOf(InvalidProfileInputException.class)
                .hasMessageContaining("Image file size must not exceed 5 MB");
    }

    @Test
    @DisplayName("Should throw validation exception when unsupported image format")
    void should_throw_validation_exception_when_unsupported_image_extension() {
        byte[] bad = "bad content".getBytes();
        FilePayload exeFile = new FilePayload("malware.exe", "application/octet-stream", bad.length, bad);

        assertThatThrownBy(() -> storageAdapter.uploadImage(exeFile, "avatars"))
                .isInstanceOf(InvalidProfileInputException.class)
                .hasMessageContaining("Unsupported image format");
    }

    @Test
    @DisplayName("Should upload raw document successfully when valid PDF provided")
    void should_upload_raw_document_successfully_when_valid_pdf_provided() {
        byte[] bytes = "pdf bytes".getBytes();
        FilePayload file = new FilePayload("resume.pdf", "application/pdf", bytes.length, bytes);
        fakeUploader.uploadResult = Map.of(
                "public_id", "searchjob/resumes/user-1/resume_abc",
                "url", "http://res.cloudinary.com/test-cloud/raw/upload/resume.pdf",
                "secure_url", "https://res.cloudinary.com/test-cloud/raw/upload/resume.pdf",
                "format", "pdf",
                "resource_type", "raw",
                "bytes", 2048L
        );

        MediaUploadResult result = storageAdapter.uploadRaw(file, "resumes/user-1");

        assertThat(result).isNotNull();
        assertThat(result.publicId()).isEqualTo("searchjob/resumes/user-1/resume_abc");
        assertThat(result.resourceType()).isEqualTo("raw");
        assertThat(result.secureUrl()).isEqualTo("https://res.cloudinary.com/test-cloud/raw/upload/resume.pdf");
    }

    @Test
    @DisplayName("Should reject an incomplete upload response as bad gateway storage failure")
    void should_reject_incomplete_upload_response() {
        byte[] content = "fake-image-bytes".getBytes();
        FilePayload file = new FilePayload("avatar.jpg", "image/jpeg", content.length, content);
        fakeUploader.uploadResult = Map.of("format", "jpg", "resource_type", "image");

        assertThatThrownBy(() -> storageAdapter.uploadImage(file, "avatars/user-1"))
                .isInstanceOf(MediaStorageException.class)
                .satisfies(ex -> assertThat(((MediaStorageException) ex).isBadGateway()).isTrue());
    }

    @Test
    @DisplayName("Should throw validation exception when raw document exceeds 10MB")
    void should_throw_validation_exception_when_raw_document_exceeds_max_size() {
        byte[] oversizedBytes = new byte[11 * 1024 * 1024];
        FilePayload oversizedFile = new FilePayload("huge_doc.pdf", "application/pdf",
                oversizedBytes.length, oversizedBytes);

        assertThatThrownBy(() -> storageAdapter.uploadRaw(oversizedFile, "documents"))
                .isInstanceOf(InvalidProfileInputException.class)
                .hasMessageContaining("Document file size must not exceed 10 MB");
    }

    @Test
    @DisplayName("Should delete asset successfully when valid publicId provided")
    void should_delete_asset_successfully_when_valid_public_id_provided() {
        String publicId = "searchjob/avatars/user-1/avatar_123";

        storageAdapter.delete(publicId, "image");

        assertThat(fakeUploader.lastDestroyedPublicId).isEqualTo(publicId);
        assertThat(fakeUploader.lastDestroyOptions).containsEntry("resource_type", "image");
    }

    @Test
    @DisplayName("Should skip deletion when publicId is blank")
    void should_skip_deletion_when_public_id_is_blank() {
        storageAdapter.delete("   ", "image");

        assertThat(fakeUploader.lastDestroyedPublicId).isNull();
    }

    @Test
    @DisplayName("Should generate transformed URL correctly")
    void should_generate_transformed_url_correctly() {
        String publicId = "searchjob/avatars/user-1/avatar_123";

        String url = storageAdapter.buildTransformedUrl(publicId, 200, 200, "thumb");

        assertThat(url).isNotNull();
        assertThat(url).contains("c_thumb", "w_200", "h_200", publicId);
    }

    private static class FakeCloudinary extends Cloudinary {
        private Uploader uploader;

        FakeCloudinary(Map<?, ?> config) {
            super(config);
        }

        void setUploader(Uploader uploader) {
            this.uploader = uploader;
        }

        @Override
        public Uploader uploader() {
            return uploader;
        }
    }

    private static class FakeUploader extends Uploader {
        Map<String, Object> uploadResult = new HashMap<>();
        RuntimeException throwOnUpload;
        byte[] lastUploadedBytes;
        Map<String, Object> lastUploadOptions = new HashMap<>();
        String lastDestroyedPublicId;
        Map<String, Object> lastDestroyOptions = new HashMap<>();

        FakeUploader(Cloudinary cloudinary) {
            super(cloudinary, new com.cloudinary.http44.UploaderStrategy());
        }

        @Override
        @SuppressWarnings({"rawtypes", "unchecked"})
        public Map upload(Object file, Map options) throws IOException {
            if (throwOnUpload != null) {
                throw throwOnUpload;
            }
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
