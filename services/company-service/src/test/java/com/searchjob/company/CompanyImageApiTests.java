package com.searchjob.company;

import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.adapter.out.persistence.entity.Company;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.adapter.out.persistence.repository.CompanyRepository;
import com.searchjob.company.adapter.out.storage.CloudinaryUploadService;
import com.searchjob.company.application.service.CompanyService;
import com.searchjob.company.application.model.ImageUploadResult;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CompanyImageApiTests {
    private static final String OWN = "/api/v1/recruiter/company";
    private static final String SECRET = "dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==";
    @Autowired MockMvc mvc;
    @Autowired CompanyRepository companies;
    @MockitoBean CloudinaryUploadService uploads;
    @MockitoSpyBean CompanyService companyService;
    private UUID owner;
    private UUID companyId;

    @BeforeEach
    void createCompany() {
        owner = UUID.randomUUID();
        Company company = new Company();
        company.setUserId(owner);
        company.setName("Image company");
        company.setDescription("Description");
        company.setTaxCode(UUID.randomUUID().toString());
        company.setLogoUrl("https://example.com/old.png");
        company.setLogoPublicId("old-logo");
        companyId = companies.saveAndFlush(company).getId();
    }

    @AfterEach
    void cleanup() {
        companies.deleteById(companyId);
    }

    @Test
    void replacesLogoAndDeletesOldImageAfterCommit() throws Exception {
        when(uploads.upload(any(), eq(companyId), eq("logo")))
                .thenReturn(new ImageUploadResult("new-logo", "https://example.com/new.png"));
        doAnswer(invocation -> {
            // A separate repository transaction must already see the committed image.
            assertEquals("new-logo", companies.findById(companyId).orElseThrow().getLogoPublicId());
            return null;
        }).when(uploads).deleteQuietly("old-logo");

        mvc.perform(multipart(OWN + "/logo").file(file()).header("Authorization", token(owner, "RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.logoUrl").value("https://example.com/new.png"))
                .andExpect(jsonPath("$.data.logoPublicId").doesNotExist());

        verify(uploads).deleteQuietly("old-logo");
    }

    @Test
    void uploadsCoverWithoutChangingLogo() throws Exception {
        when(uploads.upload(any(), eq(companyId), eq("cover")))
                .thenReturn(new ImageUploadResult("new-cover", "https://example.com/cover.png"));
        mvc.perform(multipart(OWN + "/cover").file(file()).header("Authorization", token(owner, "RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.coverImageUrl").value("https://example.com/cover.png"));
        Company company = companies.findById(companyId).orElseThrow();
        assertEquals("new-cover", company.getCoverImagePublicId());
        assertEquals("old-logo", company.getLogoPublicId());
    }

    @Test
    void removesNewImageAndRollsBackWhenDatabaseWorkFails() throws Exception {
        when(uploads.upload(any(), eq(companyId), eq("logo")))
                .thenReturn(new ImageUploadResult("new-logo", "https://example.com/new.png"));
        doThrow(new IllegalStateException("Simulated failure after flush"))
                .when(companyService).response(any());
        mvc.perform(multipart(OWN + "/logo").file(file()).header("Authorization", token(owner, "RECRUITER")))
                .andExpect(status().isInternalServerError());
        assertEquals("old-logo", companies.findById(companyId).orElseThrow().getLogoPublicId());
        verify(uploads).deleteQuietly("new-logo");
        verify(uploads, never()).deleteQuietly("old-logo");
    }

    @Test
    void preservesOldImageWhenCloudinaryFails() throws Exception {
        when(uploads.upload(any(), eq(companyId), eq("logo"))).thenThrow(
                new CompanyException(FailureType.BAD_GATEWAY, "IMAGE_UPLOAD_FAILED", "Upload failed"));
        mvc.perform(multipart(OWN + "/logo").file(file()).header("Authorization", token(owner, "RECRUITER")))
                .andExpect(status().isBadGateway());
        assertEquals("old-logo", companies.findById(companyId).orElseThrow().getLogoPublicId());
        verify(uploads, never()).deleteQuietly(any());
    }

    @Test
    void rejectsMissingFileUnauthorizedUsersAndOwnersWithoutCompany() throws Exception {
        mvc.perform(multipart(OWN + "/logo").header("Authorization", token(owner, "RECRUITER")))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(OWN + "/logo").file(file())).andExpect(status().isUnauthorized());
        mvc.perform(multipart(OWN + "/logo").file(file()).header("Authorization", token(owner, "CANDIDATE")))
                .andExpect(status().isForbidden());
        mvc.perform(multipart(OWN + "/logo").file(file())
                        .header("Authorization", token(UUID.randomUUID(), "RECRUITER")))
                .andExpect(status().isNotFound());
        verifyNoInteractions(uploads);
    }

    @Test
    void updatingCompanyDetailsPreservesUploadedImages() throws Exception {
        Company company = companies.findById(companyId).orElseThrow();
        mvc.perform(put(OWN).header("Authorization", token(owner, "RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name":"Updated company","description":"Updated description","taxCode":"%s"}
                                """.formatted(company.getTaxCode())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.logoUrl").value("https://example.com/old.png"));
        assertEquals("old-logo", companies.findById(companyId).orElseThrow().getLogoPublicId());
    }

    private MockMultipartFile file() {
        return new MockMultipartFile("file", "logo.png", "image/png", new byte[]{1});
    }

    private String token(UUID userId, String role) {
        return "Bearer " + Jwts.builder().subject(userId.toString()).claim("roles", List.of(role))
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET))).compact();
    }
}
