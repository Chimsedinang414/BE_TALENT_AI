package com.searchjob.company;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.searchjob.company.exception.CompanyException;
import com.searchjob.company.service.CloudinaryUploadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CloudinaryUploadServiceTests {
    private Cloudinary cloudinary;
    private Uploader uploader;
    private CloudinaryUploadService service;

    @BeforeEach
    void setup() {
        cloudinary = mock(Cloudinary.class);
        uploader = mock(Uploader.class);
        when(cloudinary.uploader()).thenReturn(uploader);
        service = new CloudinaryUploadService(cloudinary, "searchjob");
    }

    @Test
    void uploadsActualPngWithCompanyScopedPublicId() throws Exception {
        UUID companyId = UUID.randomUUID();
        when(uploader.upload(any(byte[].class), anyMap())).thenAnswer(invocation -> {
            Map<?, ?> options = invocation.getArgument(1);
            String publicId = (String) options.get("public_id");
            assertTrue(publicId.startsWith("searchjob/companies/" + companyId + "/logo/"));
            assertEquals("image", options.get("resource_type"));
            assertEquals(false, options.get("overwrite"));
            return Map.of("public_id", publicId, "secure_url", "https://example.com/logo.png");
        });
        var result = service.upload(png(), companyId, "logo");
        assertEquals("https://example.com/logo.png", result.secureUrl());
    }

    @Test
    void rejectsEmptyOversizedAndDisguisedFilesBeforeNetworkCall() {
        assertStatus(HttpStatus.BAD_REQUEST, new MockMultipartFile("file", new byte[0]));
        assertStatus(HttpStatus.PAYLOAD_TOO_LARGE,
                new MockMultipartFile("file", new byte[5 * 1024 * 1024 + 1]));
        assertStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                new MockMultipartFile("file", "fake.png", "image/png", "not an image".getBytes()));
        verifyNoInteractions(uploader);
    }

    @Test
    void mapsStorageIoAndRuntimeFailuresToBadGateway() throws Exception {
        when(uploader.upload(any(byte[].class), anyMap()))
                .thenThrow(new IOException("Storage unavailable"))
                .thenThrow(new IllegalStateException("SDK failure"));
        for (int i = 0; i < 2; i++) {
            var ex = assertThrows(CompanyException.class,
                    () -> service.upload(png(), UUID.randomUUID(), "logo"));
            assertEquals(HttpStatus.BAD_GATEWAY, ex.getStatus());
        }
    }

    @Test
    void cleansUpInvalidUploadResponses() throws Exception {
        when(uploader.upload(any(byte[].class), anyMap()))
                .thenReturn(Map.of("public_id", "invalid-response"));
        when(uploader.destroy(anyString(), anyMap())).thenReturn(Map.of("result", "ok"));
        var ex = assertThrows(CompanyException.class,
                () -> service.upload(png(), UUID.randomUUID(), "logo"));
        assertEquals("INVALID_UPLOAD_RESPONSE", ex.getCode());
        verify(uploader).destroy(anyString(), anyMap());
    }

    private void assertStatus(HttpStatus expected, MockMultipartFile file) {
        var ex = assertThrows(CompanyException.class,
                () -> service.upload(file, UUID.randomUUID(), "logo"));
        assertEquals(expected, ex.getStatus());
    }

    private MockMultipartFile png() throws IOException {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", output);
        return new MockMultipartFile("file", "logo.png", "image/png", output.toByteArray());
    }
}
