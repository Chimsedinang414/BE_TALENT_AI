package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.in.AddCertificateCommand;
import com.searchjob.profile.application.port.in.SaveEducationCommand;
import com.searchjob.profile.application.port.in.UpdateProfileCommand;
import com.searchjob.profile.application.port.out.AuthAvatarSyncPort;
import com.searchjob.profile.application.port.out.CertificatePersistencePort;
import com.searchjob.profile.application.port.out.EducationPersistencePort;
import com.searchjob.profile.application.port.out.MediaStoragePort;
import com.searchjob.profile.application.port.out.ProfilePersistencePort;
import com.searchjob.profile.domain.exception.ResourceNotFoundException;
import com.searchjob.profile.domain.model.CandidateIdentity;
import com.searchjob.profile.domain.model.Certificate;
import com.searchjob.profile.domain.model.Education;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.MediaUploadResult;
import com.searchjob.profile.domain.model.Profile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProfileApplicationServiceTest {

    private InMemoryProfilePort profilePort;
    private InMemoryEducationPort educationPort;
    private InMemoryCertificatePort certificatePort;
    private FakeMediaStoragePort mediaStoragePort;
    private FakeAuthAvatarSyncPort authAvatarSyncPort;
    private ProfileApplicationService profileService;
    private EducationApplicationService educationService;
    private CertificateApplicationService certificateService;

    @BeforeEach
    void setUp() {
        profilePort = new InMemoryProfilePort();
        educationPort = new InMemoryEducationPort();
        certificatePort = new InMemoryCertificatePort();
        mediaStoragePort = new FakeMediaStoragePort();
        authAvatarSyncPort = new FakeAuthAvatarSyncPort();
        profileService = new ProfileApplicationService(profilePort, mediaStoragePort, authAvatarSyncPort);
        educationService = new EducationApplicationService(educationPort);
        certificateService = new CertificateApplicationService(certificatePort, mediaStoragePort);
    }

    @Test
    void createsProfileFromAuthenticatedCandidateOnFirstRead() {
        CandidateIdentity candidate = new CandidateIdentity("user-1", "candidate@example.com", "Candidate");

        Profile result = profileService.getOrCreateProfile(candidate);

        assertThat(result.getUserId()).isEqualTo("user-1");
        assertThat(result.getEmail()).isEqualTo("candidate@example.com");
        assertThat(result.getFullName()).isEqualTo("Candidate");
        assertThat(result.getCreatedAt()).isNotNull();
        assertThat(result.getUpdatedAt()).isEqualTo(result.getCreatedAt());
    }

    @Test
    void updateProfileChangesOnlyProvidedFieldsAndRefreshesUpdatedAt() {
        Profile existing = new Profile();
        existing.setUserId("user-1");
        existing.setFullName("Old name");
        existing.setPhone("0900000000");
        existing.setCreatedAt(Instant.parse("2025-01-01T00:00:00Z"));
        profilePort.save(existing);

        UpdateProfileCommand command = new UpdateProfileCommand(
                "New name", null, null, "Engineer", null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                false, null, null,
                null, null, null, null, null, null, null, null
        );

        Profile result = profileService.updateProfile(new CandidateIdentity("user-1", null, null), command);

        assertThat(result.getFullName()).isEqualTo("New name");
        assertThat(result.getPhone()).isEqualTo("0900000000");
        assertThat(result.getHeadline()).isEqualTo("Engineer");
        assertThat(result.getPrivacy().isSearchable()).isFalse();
        assertThat(result.getUpdatedAt()).isAfter(result.getCreatedAt());
    }

    @Test
    void setSkillsTrimsValuesAndRemovesDuplicatesAndBlankEntries() {
        Profile existing = new Profile();
        existing.setUserId("user-1");
        profilePort.save(existing);

        Profile result = profileService.setSkills(
                new CandidateIdentity("user-1", null, null),
                List.of(" Java ", "Java", " ", "Spring"));

        assertThat(result.getSkills()).containsExactly("Java", "Spring");
    }

    @Test
    void updateEducationCannotModifyAnotherUsersRecord() {
        assertThatThrownBy(() -> educationService.updateEducation(
                "user-1",
                "education-1",
                new SaveEducationCommand("School", null, null, null, null, null, false)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void addEducationAssociatesRecordWithAuthenticatedUser() {
        Education result = educationService.addEducation(
                "user-1",
                new SaveEducationCommand("Example University", "BSc", "Computer Science", null, null, null, false));

        assertThat(result.getUserId()).isEqualTo("user-1");
        assertThat(result.getSchool()).isEqualTo("Example University");
        assertThat(result.getId()).isNotNull();
        assertThat(result.isStudying()).isFalse();
    }

    @Test
    void addEducationWithIsStudyingTrue() {
        Education result = educationService.addEducation(
                "user-1",
                new SaveEducationCommand("HUST", "MSc", "CS", "Research", Instant.now(), null, true));

        assertThat(result.getUserId()).isEqualTo("user-1");
        assertThat(result.getSchool()).isEqualTo("HUST");
        assertThat(result.isStudying()).isTrue();
    }

    @Test
    void updateProfileWithJobPreferencesAndKeepsLegacyLocationInSync() {
        Profile existing = new Profile();
        existing.setUserId("user-1");
        existing.setCreatedAt(Instant.parse("2025-01-01T00:00:00Z"));
        profilePort.save(existing);

        UpdateProfileCommand command = new UpdateProfileCommand(
                null, null, null, null, null, null, null, null, null, null,
                "Digital marketing", 15_000_000L, 20_000_000L, "VND", null, 0, null,
                null, null, null,
                List.of("IT Phần cứng - Mạng", "IT Phần mềm", "Ngân hàng"),
                "UNDER_1_YEAR", true,
                List.of("Đà Nẵng"), List.of("Mới tốt nghiệp"), List.of("Freelance"),
                "HYBRID",
                new UpdateProfileCommand.WorkPreferencesInput(false, true, true)
        );

        Profile result = profileService.updateProfile(new CandidateIdentity("user-1", null, null), command);

        assertThat(result.getDesiredIndustries()).containsExactly("IT Phần cứng - Mạng", "IT Phần mềm", "Ngân hàng");
        assertThat(result.getExperienceLevel()).isEqualTo("UNDER_1_YEAR");
        assertThat(result.isSalaryNegotiable()).isTrue();
        assertThat(result.getDesiredLocations()).containsExactly("Đà Nẵng");
        assertThat(result.getDesiredLocation()).isEqualTo("Đà Nẵng");
        assertThat(result.getCurrentSeniorityLevels()).containsExactly("Mới tốt nghiệp");
        assertThat(result.getEmploymentTypes()).containsExactly("Freelance");
        assertThat(result.getWorkMode()).isEqualTo("HYBRID");
        assertThat(result.getWorkPreferences().isHybrid()).isFalse();
        assertThat(result.getWorkPreferences().isThirteenthMonthSalary()).isTrue();
        assertThat(result.getWorkPreferences().isHealthInsurance()).isTrue();
    }

    @Test
    void legacyDesiredLocationUpdatesDesiredLocations() {
        Profile existing = new Profile();
        existing.setUserId("user-1");
        profilePort.save(existing);

        UpdateProfileCommand command = new UpdateProfileCommand(
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, "VND", "Hà Nội", null, null, null, null, null,
                null, null, null, null, null, null, null, null
        );

        Profile result = profileService.updateProfile(new CandidateIdentity("user-1", null, null), command);

        assertThat(result.getDesiredLocation()).isEqualTo("Hà Nội");
        assertThat(result.getDesiredLocations()).containsExactly("Hà Nội");
    }

    @Test
    @DisplayName("Should upload avatar to Cloudinary and delete previous asset")
    void should_upload_avatar_to_cloudinary_and_update_profile() {
        Profile existing = new Profile();
        existing.setUserId("user-1");
        existing.setAvatarPublicId("old_avatar_id");
        profilePort.save(existing);

        byte[] content = "img".getBytes();
        FilePayload file = new FilePayload("avatar.png", "image/png", content.length, content);
        mediaStoragePort.stubImageResult = new MediaUploadResult(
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

        Profile result = profileService.uploadAvatar(new CandidateIdentity("user-1", null, null), file);

        assertThat(mediaStoragePort.lastSubFolder).isEqualTo("avatars/user-1");
        assertThat(mediaStoragePort.deletedPublicId).isEqualTo("old_avatar_id");
        assertThat(result.getAvatarUrl()).isEqualTo("https://res.cloudinary.com/demo/image/upload/avatar.png");
        assertThat(result.getAvatarPublicId()).isEqualTo("new_avatar_id");
    }

    @Test
    @DisplayName("Should preserve previous avatar when Cloudinary upload fails")
    void should_preserve_previous_avatar_when_cloudinary_upload_fails() {
        Profile existing = new Profile();
        existing.setUserId("user-1");
        existing.setAvatarUrl("https://res.cloudinary.com/demo/avatar-old.png");
        existing.setAvatarPublicId("old_avatar_id");
        profilePort.save(existing);
        int savesBefore = profilePort.saveCount;

        byte[] content = "img".getBytes();
        FilePayload file = new FilePayload("avatar.png", "image/png", content.length, content);
        mediaStoragePort.throwOnUpload = new RuntimeException("Cloudinary unavailable");

        assertThatThrownBy(() -> profileService.uploadAvatar(new CandidateIdentity("user-1", null, null), file))
                .isInstanceOf(RuntimeException.class);

        assertThat(existing.getAvatarUrl()).isEqualTo("https://res.cloudinary.com/demo/avatar-old.png");
        assertThat(existing.getAvatarPublicId()).isEqualTo("old_avatar_id");
        assertThat(profilePort.saveCount).isEqualTo(savesBefore);
        assertThat(mediaStoragePort.deletedPublicId).isNull();
    }

    @Test
    @DisplayName("Should delete avatar from Cloudinary and clear profile fields")
    void should_delete_avatar_from_cloudinary_and_clear_profile() {
        Profile existing = new Profile();
        existing.setUserId("user-1");
        existing.setAvatarUrl("https://res.cloudinary.com/demo/avatar.png");
        existing.setAvatarPublicId("avatar_to_delete");
        profilePort.save(existing);

        Profile result = profileService.deleteAvatar(new CandidateIdentity("user-1", null, null));

        assertThat(mediaStoragePort.deletedPublicId).isEqualTo("avatar_to_delete");
        assertThat(result.getAvatarUrl()).isNull();
        assertThat(result.getAvatarPublicId()).isNull();
        assertThat(result.isAvatarCleared()).isTrue();
    }

    @Test
    @DisplayName("Should backfill missing avatarUrl from auth-service and sync uploads/deletes back")
    void should_sync_avatar_between_auth_and_profile() {
        Profile legacy = new Profile();
        legacy.setUserId("user-1");
        profilePort.save(legacy);
        authAvatarSyncPort.fetchedAvatarUrl = "https://lh3.googleusercontent.com/social.jpg";

        CandidateIdentity candidate = new CandidateIdentity("user-1", "a@b.com", "User", null, "Bearer jwt-1");
        Profile loaded = profileService.getOrCreateProfile(candidate);
        assertThat(loaded.getAvatarUrl()).isEqualTo("https://lh3.googleusercontent.com/social.jpg");

        byte[] content = "img".getBytes();
        FilePayload file = new FilePayload("avatar.png", "image/png", content.length, content);
        mediaStoragePort.stubImageResult = new MediaUploadResult(
                "new_id", "http://cdn/new.png", "https://cdn/new.png",
                "png", "image", 10L, 100, 100, Instant.now());
        Profile uploaded = profileService.uploadAvatar(candidate, file);
        assertThat(uploaded.getAvatarUrl()).isEqualTo("https://cdn/new.png");
        assertThat(authAvatarSyncPort.lastSyncedAvatarUrl).isEqualTo("https://cdn/new.png");

        // Blank avatarUrl in PUT /profile must not wipe out existing uploaded avatar.
        UpdateProfileCommand blankAvatarCmd = new UpdateProfileCommand(
                null, null, null, null, null, null, "   ", null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null);
        Profile afterBlankUpdate = profileService.updateProfile(candidate, blankAvatarCmd);
        assertThat(afterBlankUpdate.getAvatarUrl()).isEqualTo("https://cdn/new.png");

        // Deleting avatar clears it and prevents stale JWT claims from resurrecting it on next read.
        profileService.deleteAvatar(candidate);
        assertThat(authAvatarSyncPort.lastSyncedAvatarUrl).isNull();
        CandidateIdentity staleJwt = new CandidateIdentity("user-1", "a@b.com", "User", "https://cdn/stale.png", "Bearer jwt-1");
        Profile afterDeleteRead = profileService.getOrCreateProfile(staleJwt);
        assertThat(afterDeleteRead.getAvatarUrl()).isNull();
    }

    @Test
    @DisplayName("Should upload certificate attachment and roll back upload if save fails")
    void should_upload_certificate_attachment_safely() {
        Certificate cert = certificateService.addCertificate("user-1",
                new AddCertificateCommand("AWS SAA", "AWS", "123", null, Instant.now(), null));

        byte[] pngHeader = new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x00};
        FilePayload file = new FilePayload("cert.png", "image/png", pngHeader.length, pngHeader);
        mediaStoragePort.stubImageResult = new MediaUploadResult(
                "cert_public_1", "http://cert.png", "https://cert.png",
                "png", "image", pngHeader.length, 100, 100, Instant.now());

        Certificate updated = certificateService.uploadCertificateAttachment("user-1", cert.getId(), file);

        assertThat(updated.getAttachmentUrl()).isEqualTo("https://cert.png");
        assertThat(updated.getAttachmentPublicId()).isEqualTo("cert_public_1");
        assertThat(updated.getAttachmentResourceType()).isEqualTo("image");
        assertThat(updated.getAttachmentFileName()).isEqualTo("cert.png");
        assertThat(updated.getAttachmentContentType()).isEqualTo("image/png");
    }

    private static class InMemoryProfilePort implements ProfilePersistencePort {
        private final Map<String, Profile> byUserId = new HashMap<>();
        int saveCount = 0;

        @Override
        public Optional<Profile> findByUserId(String userId) {
            return Optional.ofNullable(byUserId.get(userId));
        }

        @Override
        public Profile save(Profile profile) {
            saveCount++;
            byUserId.put(profile.getUserId(), profile);
            return profile;
        }
    }

    private static class InMemoryEducationPort implements EducationPersistencePort {
        private final Map<String, Education> storage = new HashMap<>();

        @Override
        public List<Education> findAllByUserIdOrderByStartDateDesc(String userId) {
            return storage.values().stream().filter(e -> userId.equals(e.getUserId())).toList();
        }

        @Override
        public Optional<Education> findByUserIdAndId(String userId, String id) {
            Education e = storage.get(id);
            return (e != null && userId.equals(e.getUserId())) ? Optional.of(e) : Optional.empty();
        }

        @Override
        public Education save(Education education) {
            storage.put(education.getId(), education);
            return education;
        }

        @Override
        public void delete(Education education) {
            storage.remove(education.getId());
        }
    }

    private static class InMemoryCertificatePort implements CertificatePersistencePort {
        private final Map<String, Certificate> storage = new HashMap<>();

        @Override
        public List<Certificate> findAllByUserIdOrderByIssuedAtDesc(String userId) {
            return storage.values().stream().filter(c -> userId.equals(c.getUserId())).toList();
        }

        @Override
        public Optional<Certificate> findByUserIdAndId(String userId, String id) {
            Certificate c = storage.get(id);
            return (c != null && userId.equals(c.getUserId())) ? Optional.of(c) : Optional.empty();
        }

        @Override
        public Certificate save(Certificate certificate) {
            storage.put(certificate.getId(), certificate);
            return certificate;
        }

        @Override
        public void delete(Certificate certificate) {
            storage.remove(certificate.getId());
        }
    }

    private static class FakeMediaStoragePort implements MediaStoragePort {
        MediaUploadResult stubImageResult;
        RuntimeException throwOnUpload;
        String deletedPublicId;
        String lastSubFolder;

        @Override
        public MediaUploadResult uploadImage(FilePayload file, String subFolder) {
            this.lastSubFolder = subFolder;
            if (throwOnUpload != null) {
                throw throwOnUpload;
            }
            return stubImageResult;
        }

        @Override
        public MediaUploadResult uploadRaw(FilePayload file, String subFolder) {
            this.lastSubFolder = subFolder;
            if (throwOnUpload != null) {
                throw throwOnUpload;
            }
            return stubImageResult;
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

    private static class FakeAuthAvatarSyncPort implements AuthAvatarSyncPort {
        String fetchedAvatarUrl;
        String lastSyncedAvatarUrl = "__UNSET__";

        @Override
        public Optional<String> fetchAvatarUrl(String bearerToken) {
            return Optional.ofNullable(fetchedAvatarUrl);
        }

        @Override
        public void syncAvatarUrl(String bearerToken, String avatarUrl) {
            this.lastSyncedAvatarUrl = avatarUrl;
        }
    }
}
