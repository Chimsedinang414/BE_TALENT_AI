package com.searchjob.application;

import com.cloudinary.*;
import com.cloudinary.api.ApiResponse;
import com.searchjob.application.usecase.model.Resume;
import com.searchjob.application.domain.JobApplication;
import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.infrastructure.storage.ResumeStorage;
import org.junit.jupiter.api.*;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ResumeStorageTests {
    static final UUID USER = UUID.randomUUID(), ID = UUID.randomUUID();
    static final String SOURCE = "searchjob/resumes/" + USER + "/resume.pdf";
    static final String URL = "https://res.cloudinary.com/test-cloud/raw/upload/v123/" + SOURCE;
    static final String KEY = "searchjob/applications/" + ID + "/resume.pdf";
    static final Instant NOW = Instant.parse("2026-11-05T00:00:00Z");
    Cloudinary cloudinary;
    Uploader uploader;
    Api api;
    ResumeStorage storage;

    @BeforeEach void setup() {
        cloudinary = spy(new Cloudinary(Map.of("cloud_name", "test-cloud", "api_key", "fixture-key",
                "api_secret", "fixture-secret", "secure", true)));
        uploader = mock(Uploader.class); api = mock(Api.class);
        doReturn(uploader).when(cloudinary).uploader(); doReturn(api).when(cloudinary).api();
        storage = new ResumeStorage(cloudinary, "test-cloud", "searchjob", Clock.fixed(NOW, ZoneOffset.UTC));
    }
    Resume resume(String url, String provider, UUID owner, long size, String type) {
        return new Resume(UUID.randomUUID(), owner, url, provider, SOURCE, "resume.pdf", type, size, 1);
    }
    Map<String,Object> uploaded(long bytes) {
        return Map.of("public_id",KEY,"bytes",bytes,"resource_type","raw","type","authenticated");
    }

    @Test void acceptsProfileCloudinaryResponseWithoutObjectKey() throws Exception {
        // Shape returned by Profile's Resume entity, including fields unknown to Application.
        String json = """
            {"id":"%s","userId":"%s","cvId":"%s","fileUrl":"%s","storageProvider":"CLOUDINARY",
             "cloudinaryPublicId":"%s","fileName":"resume.pdf","contentType":"application/pdf",
             "sizeBytes":42,"version":1,"isDefault":true,"parsingStatus":"PENDING"}
            """.formatted(ID,USER,ID,URL,SOURCE);
        Resume source = new ObjectMapper().readValue(json,Resume.class);
        when(uploader.upload(eq(URL),anyMap())).thenAnswer(invocation -> {
            Map<String,Object> options = invocation.getArgument(1);
            assertEquals("authenticated",options.get("type")); assertEquals("raw",options.get("resource_type"));
            assertEquals(false,options.get("overwrite")); assertEquals(KEY,options.get("public_id"));
            return uploaded(42);
        });
        assertEquals(KEY,storage.copy(ID,USER,source));
    }

    @Test void rejectsForeignUrlsAndWrongOwnershipBeforeRemoteUpload() {
        for (String url : List.of("http://127.0.0.1/private",URL.replace("test-cloud","another-cloud"),
                URL.replace("res.cloudinary.com","res.cloudinary.com.evil.test"),URL+"?redirect=1",
                URL.replace("/raw/upload/","/image/upload/"),URL.replace("/v123/","/../"),
                "https://res.cloudinary.com@test.invalid/test-cloud/raw/upload/v1/"+SOURCE)) {
            assertEquals(ApplicationException.Kind.UNAVAILABLE,assertThrows(ApplicationException.class,()->storage.copy(ID,USER,
                    resume(url,"CLOUDINARY",USER,42,"application/pdf"))).kind());
        }
        assertThrows(ApplicationException.class,()->storage.copy(ID,USER,resume(URL,"CLOUDINARY",UUID.randomUUID(),42,"application/pdf")));
        assertThrows(ApplicationException.class,()->storage.copy(ID,USER,resume(URL,"UNSUPPORTED",USER,42,"application/pdf")));
        verifyNoInteractions(uploader);
    }

    @Test void rejectsInvalidSizeOrMimeTypeBeforeUpload() {
        for (long size : new long[]{0,-1,5242881})
            assertThrows(ApplicationException.class,()->storage.copy(ID,USER,resume(URL,"CLOUDINARY",USER,size,"application/pdf")));
        assertThrows(ApplicationException.class,()->storage.copy(ID,USER,resume(URL,"CLOUDINARY",USER,42,"text/html")));
        verifyNoInteractions(uploader);
    }

    @Test void mismatchedCopyAndUncertainUploadAreCleanedUp() throws Exception {
        when(uploader.upload(any(),anyMap())).thenReturn(uploaded(41));
        assertThrows(ApplicationException.class,()->storage.copy(ID,USER,resume(URL,"CLOUDINARY",USER,42,"application/pdf")));
        verify(uploader).destroy(eq(KEY),argThat(options->"authenticated".equals(options.get("type"))));
        when(uploader.upload(any(),anyMap())).thenThrow(new IOException("Timeout after upload"));
        assertThrows(ApplicationException.class,()->storage.copy(ID,USER,resume(URL,"CLOUDINARY",USER,42,"application/pdf")));
        verify(uploader,times(2)).destroy(eq(KEY),anyMap());
    }

    @Test void docxSnapshotKeepsItsExtension() throws Exception {
        String key = KEY.replace(".pdf",".docx");
        when(uploader.upload(any(),anyMap())).thenReturn(Map.of("public_id",key,"bytes",42,
                "resource_type","raw","type","authenticated"));
        assertEquals(key,storage.copy(ID,USER,resume(URL,"CLOUDINARY",USER,42,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document")));
    }

    @Test void privateDownloadUsesRealSdkSignatureAndFiveMinuteExpiry() throws Exception {
        var application = new JobApplication();
        application.setResumeObjectKey(KEY);
        when(api.resource(eq(KEY),anyMap())).thenReturn(mock(ApiResponse.class));
        var download = storage.download(application);
        assertEquals(NOW.plusSeconds(300),download.expiresAt());
        assertTrue(download.url().startsWith("https://api.cloudinary.com/v1_1/test-cloud/raw/download?"),download.url());
        assertTrue(download.url().contains("signature="));
        assertTrue(download.url().contains("expires_at="+NOW.plusSeconds(300).getEpochSecond()));
        assertTrue(download.url().contains("type=authenticated"));
        assertFalse(download.url().contains("format="));
        assertFalse(download.url().contains("fixture-secret"));
    }

    @Test void disabledStorageRejectsOperationsWithoutRemoteCalls() {
        storage = new ResumeStorage(cloudinary, "", "searchjob", Clock.fixed(NOW, ZoneOffset.UTC), false);
        assertEquals(ApplicationException.Kind.UNAVAILABLE, assertThrows(ApplicationException.class, () -> storage.copy(ID, USER,
                resume(URL, "CLOUDINARY", USER, 42, "application/pdf"))).kind());
        assertEquals(ApplicationException.Kind.UNAVAILABLE, assertThrows(ApplicationException.class,
                () -> storage.download(new JobApplication())).kind());
        assertEquals(ApplicationException.Kind.UNAVAILABLE, assertThrows(ApplicationException.class, storage::checkReady).kind());
        storage.discard(KEY);
        verifyNoInteractions(uploader, api);
    }

    @Test void storageOutagesMapToDependencyErrors() throws Exception {
        when(api.ping(anyMap())).thenThrow(new IOException("Offline"));
        assertEquals("DEPENDENCY_UNAVAILABLE",assertThrows(ApplicationException.class,storage::checkReady).code());
    }
}
