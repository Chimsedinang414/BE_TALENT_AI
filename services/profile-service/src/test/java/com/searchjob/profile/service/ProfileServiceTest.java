package com.searchjob.profile.service;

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
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProfileServiceTest {
    private ProfileRepository profiles;
    private EducationRepository educations;
    private ExperienceRepository experiences;
    private CertificateRepository certificates;
    private ProfileService service;

    @BeforeEach
    void setUp() {
        profiles = mock(ProfileRepository.class);
        educations = mock(EducationRepository.class);
        experiences = mock(ExperienceRepository.class);
        certificates = mock(CertificateRepository.class);
        service = new ProfileService(profiles, educations, experiences, certificates);
    }

    @Test
    void createsProfileFromAuthenticatedUserClaimsOnFirstRead() {
        Claims claims = mock(Claims.class);
        when(claims.get("email", String.class)).thenReturn("candidate@example.com");
        when(claims.get("displayName", String.class)).thenReturn("Candidate");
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

        Profile result = service.updateProfile("user-1", mock(Claims.class),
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

        Profile result = service.setSkills("user-1", mock(Claims.class), List.of(" Java ", "Java", " ", "Spring"));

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
                "Hanoi", "http://avatar", dob, "MALE", "123 Cau Giay",
                "Tech Lead", 30000000L, 50000000L, "VND", "Hanoi Hybrid", 6, "ACTIVELY_LOOKING",
                true, true, false
        );

        Profile result = service.updateProfile("user-1", mock(Claims.class), request);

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
    void addEducationWithIsStudyingTrue() {
        when(educations.save(any(Education.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Education result = service.addEducation("user-1",
                new EducationRequest("HUST", "MSc", "CS", "Research", Instant.now(), null, true));

        assertEquals("user-1", result.userId);
        assertEquals("HUST", result.school);
        assertTrue(result.isStudying);
    }
}
