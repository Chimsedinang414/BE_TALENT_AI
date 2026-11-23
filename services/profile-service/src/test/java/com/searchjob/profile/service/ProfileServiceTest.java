package com.searchjob.profile.service;

import com.searchjob.profile.cloudinary.CloudinaryService;
import com.searchjob.profile.cloudinary.CloudinaryUploadResult;
import com.searchjob.profile.dto.EducationRequest;
import com.searchjob.profile.dto.ProfileUpdateRequest;
import com.searchjob.profile.entity.Education;
import com.searchjob.profile.entity.Profile;
import com.searchjob.profile.repository.CertificateRepository;
import com.searchjob.profile.repository.EducationRepository;
import com.searchjob.profile.repository.ExperienceRepository;
import com.searchjob.profile.repository.ProfileRepository;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProfileServiceTest {
    private ProfileRepository profiles;
    private EducationRepository educations;
    private ExperienceRepository experiences;
    private CertificateRepository certificates;
    private CloudinaryService cloudinaryService;
    private ProfileService service;

    @BeforeEach
    void setUp() {
        profiles = mock(ProfileRepository.class);
        educations = mock(EducationRepository.class);
        experiences = mock(ExperienceRepository.class);
        certificates = mock(CertificateRepository.class);
        cloudinaryService = mock(CloudinaryService.class);
        service = new ProfileService(profiles, educations, experiences, certificates, cloudinaryService);
    }

    private Claims fakeClaims(String email, String displayName) {
        return (Claims) Proxy.newProxyInstance(
                Claims.class.getClassLoader(),
                new Class<?>[]{Claims.class},
                (proxy, method, args) -> {
                    if ("get".equals(method.getName()) && args != null && args.length == 2) {
                        if ("email".equals(args[0])) return email;
                        if ("displayName".equals(args[0])) return displayName;
                    }
                    return null;
                }
        );
    }

    @Test
    void createsProfileFromAuthenticatedUserClaimsOnFirstRead() {
        Claims claims = fakeClaims("candidate@example.com", "Candidate");
        when(profiles.findByUserId("user-1")).thenReturn(Optional.empty());
        when(profiles.save(any(Profile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Profile result = service.getOrCreate("user-1", claims);

        assertEquals("user-1", result.userId);
        assertEquals("candidate@example.com", result.email);
        assertEquals("Candidate", result.fullName);
        assertNotNull(result.createdAt);
        assertEquals(result.createdAt, result.updatedAt);
        verify(profiles).save(any(Profile.class));
    }

    @Test
    void updateProfileChangesOnlyProvidedFieldsAndRefreshesUpdatedAt() {
        Profile profile = new Profile();
        profile.userId = "user-1";
        profile.fullName = "Old name";
        profile.phone = "0900000000";
        profile.createdAt = Instant.parse("2025-01-01T00:00:00Z");
        when(profiles.findByUserId("user-1")).thenReturn(Optional.of(profile));
        when(profiles.save(any(Profile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Profile result = service.updateProfile("user-1", fakeClaims(null, null),
                new ProfileUpdateRequest("New name", null, null, "Engineer", null, null, null, false, null, null));

        assertEquals("New name", result.fullName);
        assertEquals("0900000000", result.phone);
        assertEquals("Engineer", result.headline);
        assertFalse(result.privacy.isSearchable);
        assertTrue(result.updatedAt.isAfter(result.createdAt));
    }

    @Test
    void setSkillsTrimsValuesAndRemovesDuplicatesAndBlankEntries() {
        Profile profile = new Profile();
        profile.userId = "user-1";
        when(profiles.findByUserId("user-1")).thenReturn(Optional.of(profile));
        when(profiles.save(any(Profile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Profile result = service.setSkills("user-1", fakeClaims(null, null), List.of(" Java ", "Java", " ", "Spring"));

        assertEquals(List.of("Java", "Spring"), result.skills);
    }

    @Test
    void updateEducationCannotModifyAnotherUsersRecord() {
        when(educations.findByUserIdAndId("user-1", "education-1")).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.updateEducation("user-1", "education-1",
                        new EducationRequest("School", null, null, null, null, null)));

        assertEquals(404, exception.getStatusCode().value());
        verify(educations, never()).save(any(Education.class));
    }

    @Test
    void addEducationAssociatesRecordWithAuthenticatedUser() {
        when(educations.save(any(Education.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Education result = service.addEducation("user-1",
                new EducationRequest("Example University", "BSc", "Computer Science", null, null, null));

        assertEquals("user-1", result.userId);
        assertEquals("Example University", result.school);
        assertNotNull(result.id);
        assertFalse(result.isStudying);
    }

    @Test
    void updateProfileWithCareerPreferencesAndDemographics() {
        Profile profile = new Profile();
        profile.userId = "user-1";
        profile.createdAt = Instant.parse("2025-01-01T00:00:00Z");
        when(profiles.findByUserId("user-1")).thenReturn(Optional.of(profile));
        when(profiles.save(any(Profile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Instant dob = Instant.parse("1998-05-15T00:00:00Z");
        ProfileUpdateRequest request = new ProfileUpdateRequest(
                "Nguyen Van A", "a@example.com", "+84901234567", "Senior Dev", "Summary",
                "Hanoi", "http://avatar", dob, "MALE", "123 Đà Nẵng",
                "Tech Lead", 30000000L, 50000000L, "VND", "Hanoi Hybrid", 6, "ACTIVELY_LOOKING",
                true, true, false
        );

        Profile result = service.updateProfile("user-1", fakeClaims(null, null), request);

        assertEquals("MALE", result.gender);
        assertEquals(dob, result.dob);
        assertEquals("123 Đà Nẵng", result.address);
        assertEquals("Tech Lead", result.desiredJobTitle);
        assertEquals(30000000L, result.minDesiredSalary);
        assertEquals(50000000L, result.maxDesiredSalary);
        assertEquals("VND", result.currency);
        assertEquals("Hanoi Hybrid", result.desiredLocation);
        assertEquals(6, result.yearsOfExperience);
        assertEquals("ACTIVELY_LOOKING", result.jobSearchStatus); 
        assertTrue(result.privacy.isSearchable);
    }

    @Test
    void updateProfileWithJobPreferencesAndKeepsLegacyLocationInSync() {
        Profile profile = new Profile();
        profile.userId = "user-1";
        profile.createdAt = Instant.parse("2025-01-01T00:00:00Z");
        when(profiles.findByUserId("user-1")).thenReturn(Optional.of(profile));
        when(profiles.save(any(Profile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProfileUpdateRequest request = new ProfileUpdateRequest(
                null, null, null, null, null, null, null, null, null, null,
                "Digital marketing", 15_000_000L, 20_000_000L, "VND", null, 0, null,
                null, null, null,
                List.of("IT Phần cứng - Mạng", "IT Phần mềm", "Ngân hàng"),
                "UNDER_1_YEAR", true,
                List.of("Đà Nẵng"), List.of("Mới tốt nghiệp"), List.of("Freelance"),
                "HYBRID",
                new ProfileUpdateRequest.WorkPreferencesRequest(false, true, true)
        );

        Profile result = service.updateProfile("user-1", fakeClaims(null, null), request);

        assertEquals(List.of("IT Phần cứng - Mạng", "IT Phần mềm", "Ngân hàng"), result.desiredIndustries);
        assertEquals("UNDER_1_YEAR", result.experienceLevel);
        assertTrue(result.salaryNegotiable);
        assertEquals(List.of("Đà Nẵng"), result.desiredLocations);
        assertEquals("Đà Nẵng", result.desiredLocation);
        assertEquals(List.of("Mới tốt nghiệp"), result.currentSeniorityLevels);
        assertEquals(List.of("Freelance"), result.employmentTypes);
        assertEquals("HYBRID", result.workMode);
        assertFalse(result.workPreferences.hybrid);
        assertTrue(result.workPreferences.thirteenthMonthSalary);
        assertTrue(result.workPreferences.healthInsurance);
    }

    @Test
    void legacyDesiredLocationUpdatesDesiredLocations() {
        Profile profile = new Profile();
        profile.userId = "user-1";
        when(profiles.findByUserId("user-1")).thenReturn(Optional.of(profile));
        when(profiles.save(any(Profile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Profile result = service.updateProfile("user-1", fakeClaims(null, null),
                new ProfileUpdateRequest(null, null, null, null, null, null, null, null, null, null,
                        null, null, null, "VND", "Hà Nội", null, null, null, null, null));

        assertEquals("Hà Nội", result.desiredLocation);
        assertEquals(List.of("Hà Nội"), result.desiredLocations);
    }

    @Test
    void addEducationWithIsStudyingTrue() {
        when(educations.save(any(Education.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Education result = service.addEducation("user-1",
                new EducationRequest("HUST", "MSc", "CS", "Research", Instant.now(), null, true));

        assertEquals("user-1", result.userId);
        assertEquals("HUST", result.school);
        assertTrue(result.isStudying);
    }

    @Test
    @DisplayName("Should upload avatar to Cloudinary and update profile with avatarUrl and avatarPublicId")
    void should_upload_avatar_to_cloudinary_and_update_profile() {
        Profile profile = new Profile();
        profile.userId = "user-1";
        profile.avatarPublicId = "old_avatar_id";
        when(profiles.findByUserId("user-1")).thenReturn(Optional.of(profile));
        when(profiles.save(any(Profile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", "img".getBytes());
        CloudinaryUploadResult uploadResult = new CloudinaryUploadResult(
                "new_avatar_id",
                "http://res.cloudinary.com/demo/image/upload/avatar.png",
                "https://res.cloudinary.com/demo/image/upload/avatar.png",
                "png",
                "image",
                100L,
                200,
                200,
                Instant.now()
        );
        when(cloudinaryService.uploadImage(eq(file), eq("avatars/user-1"))).thenReturn(uploadResult);

        Profile result = service.uploadAvatar("user-1", fakeClaims(null, null), file);

        verify(cloudinaryService).delete("old_avatar_id", "image");
        verify(cloudinaryService).uploadImage(eq(file), eq("avatars/user-1"));
        assertThat(result.avatarUrl).isEqualTo("https://res.cloudinary.com/demo/image/upload/avatar.png");
        assertThat(result.avatarPublicId).isEqualTo("new_avatar_id");
    }

    @Test
    @DisplayName("Should preserve the previous avatar when Cloudinary upload fails")
    void should_preserve_previous_avatar_when_cloudinary_upload_fails() {
        Profile profile = new Profile();
        profile.userId = "user-1";
        profile.avatarUrl = "https://res.cloudinary.com/demo/avatar-old.png";
        profile.avatarPublicId = "old_avatar_id";
        when(profiles.findByUserId("user-1")).thenReturn(Optional.of(profile));

        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", "img".getBytes());
        when(cloudinaryService.uploadImage(eq(file), eq("avatars/user-1")))
                .thenThrow(new RuntimeException("Cloudinary unavailable"));

        assertThrows(RuntimeException.class, () -> service.uploadAvatar("user-1", fakeClaims(null, null), file));

        assertEquals("https://res.cloudinary.com/demo/avatar-old.png", profile.avatarUrl);
        assertEquals("old_avatar_id", profile.avatarPublicId);
        verify(profiles, never()).save(any(Profile.class));
        verify(cloudinaryService, never()).delete(anyString(), anyString());
    }

    @Test
    @DisplayName("Should delete avatar from Cloudinary and clear profile fields")
    void should_delete_avatar_from_cloudinary_and_clear_profile() {
        Profile profile = new Profile();
        profile.userId = "user-1";
        profile.avatarUrl = "https://res.cloudinary.com/demo/avatar.png";
        profile.avatarPublicId = "avatar_to_delete";
        when(profiles.findByUserId("user-1")).thenReturn(Optional.of(profile));
        when(profiles.save(any(Profile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Profile result = service.deleteAvatar("user-1", fakeClaims(null, null));

        verify(cloudinaryService).delete("avatar_to_delete", "image");
        assertThat(result.avatarUrl).isNull();
        assertThat(result.avatarPublicId).isNull();
    }
}
