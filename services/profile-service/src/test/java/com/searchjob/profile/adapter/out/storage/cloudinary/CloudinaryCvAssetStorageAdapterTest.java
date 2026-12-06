package com.searchjob.profile.adapter.out.storage.cloudinary;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.searchjob.profile.domain.exception.CvServiceUnavailableException;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.cv.CvMediaData;
import com.searchjob.profile.domain.model.cv.CvStoredAssetUpload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CloudinaryCvAssetStorageAdapterTest {

    private FakeCloudinary fakeCloudinary;
    private FakeUploader fakeUploader;

    @Mock
    private HttpClient httpClient;

    private CloudinaryCvAssetStorageAdapter adapter;

    @BeforeEach
    void setUp() {
        fakeCloudinary = new FakeCloudinary(Map.of(
                "cloud_name", "test-cloud",
                "api_key", "test-key",
                "api_secret", "test-secret",
                "secure", true
        ));
        fakeUploader = new FakeUploader(fakeCloudinary);
        fakeCloudinary.setUploader(fakeUploader);
        adapter = new CloudinaryCvAssetStorageAdapter(fakeCloudinary, "searchjob", httpClient);
    }

    @Test
    @DisplayName("Should upload original CV image without cropping or resizing transformations")
    void should_upload_original_image_without_transformations() {
        byte[] content = "raw-png-bytes".getBytes();
        FilePayload file = new FilePayload("avatar.png", "image/png", content.length, content);
        fakeUploader.uploadResult = Map.of(
                "public_id", "searchjob/cv-assets/user-1/asset-123",
                "resource_type", "image",
                "format", "png",
                "width", 800,
                "height", 600,
                "bytes", 4096L
        );

        CvStoredAssetUpload result = adapter.uploadOriginalImage(file, "user-1", "asset-123");

        assertThat(result.storageProvider()).isEqualTo("CLOUDINARY");
        assertThat(result.storageKey()).isEqualTo("searchjob/cv-assets/user-1/asset-123");
        assertThat(result.resourceType()).isEqualTo("image");
        assertThat(result.mimeType()).isEqualTo("image/png");
        assertThat(result.width()).isEqualTo(800);
        assertThat(result.height()).isEqualTo(600);
        assertThat(result.sizeBytes()).isEqualTo(4096L);

        assertThat(fakeUploader.lastUploadedBytes).isEqualTo(content);
        assertThat(fakeUploader.lastUploadOptions).containsEntry("folder", "searchjob/cv-assets/user-1");
        assertThat(fakeUploader.lastUploadOptions).containsEntry("resource_type", "image");
        assertThat(fakeUploader.lastUploadOptions).doesNotContainKeys("transformation", "width", "height", "crop");
    }

    @Test
    @DisplayName("Should throw CvServiceUnavailableException when Cloudinary credentials are blank")
    void should_throw_when_credentials_blank() {
        Cloudinary unconfigured = new Cloudinary(Map.of(
                "cloud_name", "",
                "api_key", "key",
                "api_secret", "secret"
        ));
        CloudinaryCvAssetStorageAdapter unconfiguredAdapter =
                new CloudinaryCvAssetStorageAdapter(unconfigured, "searchjob", httpClient);
        FilePayload file = new FilePayload("a.png", "image/png", 4L, new byte[]{1, 2, 3, 4});

        assertThatThrownBy(() -> unconfiguredAdapter.uploadOriginalImage(file, "user-1", "asset-1"))
                .isInstanceOf(CvServiceUnavailableException.class);
        assertThatThrownBy(() -> unconfiguredAdapter.downloadBytes("key", "image"))
                .isInstanceOf(CvServiceUnavailableException.class);
    }

    @Test
    @DisplayName("Should throw CvServiceUnavailableException when Cloudinary upload fails")
    void should_throw_when_upload_fails() {
        FilePayload file = new FilePayload("a.png", "image/png", 4L, new byte[]{1, 2, 3, 4});
        fakeUploader.throwOnUpload = new IOException("network error");

        assertThatThrownBy(() -> adapter.uploadOriginalImage(file, "user-1", "asset-1"))
                .isInstanceOf(CvServiceUnavailableException.class);
    }

    @Test
    @DisplayName("Should download bytes from signed secure Cloudinary URL and normalize Content-Type")
    @SuppressWarnings("unchecked")
    void should_download_bytes_from_signed_url() throws Exception {
        byte[] bytes = new byte[]{10, 20, 30};
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(bytes);
        when(response.headers()).thenReturn(HttpHeaders.of(
                Map.of("Content-Type", List.of("image/jpeg; charset=binary")),
                (a, b) -> true
        ));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        CvMediaData media = adapter.downloadBytes("searchjob/cv-assets/user-1/avatar.jpg", "image");

        assertThat(media.content()).isEqualTo(bytes);
        assertThat(media.mimeType()).isEqualTo("image/jpeg");
    }

    @Test
    @DisplayName("Should infer mime type from storageKey when Cloudinary returns octet-stream")
    @SuppressWarnings("unchecked")
    void should_infer_mime_type_when_octet_stream() throws Exception {
        byte[] bytes = new byte[]{10, 20, 30};
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(bytes);
        when(response.headers()).thenReturn(HttpHeaders.of(
                Map.of("Content-Type", List.of("application/octet-stream")),
                (a, b) -> true
        ));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        CvMediaData media = adapter.downloadBytes("searchjob/cv-assets/user-1/avatar.webp", "image");

        assertThat(media.mimeType()).isEqualTo("image/webp");
    }

    @Test
    @DisplayName("Should throw CvServiceUnavailableException when Cloudinary download returns non-200 or IO error")
    @SuppressWarnings("unchecked")
    void should_throw_when_download_fails() throws Exception {
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(404);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        assertThatThrownBy(() -> adapter.downloadBytes("searchjob/cv-assets/user-1/missing.png", "image"))
                .isInstanceOf(CvServiceUnavailableException.class);

        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new IOException("timeout"));

        assertThatThrownBy(() -> adapter.downloadBytes("searchjob/cv-assets/user-1/missing.png", "image"))
                .isInstanceOf(CvServiceUnavailableException.class);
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
        IOException throwOnUpload;
        byte[] lastUploadedBytes;
        Map<String, Object> lastUploadOptions = new HashMap<>();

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
    }
}
