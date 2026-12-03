package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.in.ProfileUseCases;
import com.searchjob.profile.application.port.in.UpdateProfileCommand;
import com.searchjob.profile.application.port.out.AuthAvatarSyncPort;
import com.searchjob.profile.application.port.out.MediaStoragePort;
import com.searchjob.profile.application.port.out.ProfilePersistencePort;
import com.searchjob.profile.domain.model.CandidateIdentity;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.MediaUploadResult;
import com.searchjob.profile.domain.model.Profile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Pure Java application service implementing candidate profile, avatar, and skills use cases.
 */
public class ProfileApplicationService implements ProfileUseCases {

    private static final Logger log = LoggerFactory.getLogger(ProfileApplicationService.class);

    private final ProfilePersistencePort profilePort;
    private final MediaStoragePort mediaStoragePort;
    private final AuthAvatarSyncPort authAvatarSyncPort;

    public ProfileApplicationService(
            ProfilePersistencePort profilePort,
            MediaStoragePort mediaStoragePort,
            AuthAvatarSyncPort authAvatarSyncPort) {
        this.profilePort = profilePort;
        this.mediaStoragePort = mediaStoragePort;
        this.authAvatarSyncPort = authAvatarSyncPort;
    }

    public ProfileApplicationService(ProfilePersistencePort profilePort, MediaStoragePort mediaStoragePort) {
        this(profilePort, mediaStoragePort, null);
    }

    public ProfileApplicationService(ProfilePersistencePort profilePort) {
        this(profilePort, null, null);
    }

    @Override
    public Profile getOrCreateProfile(CandidateIdentity candidate) {
        Optional<Profile> existing = profilePort.findByUserId(candidate.userId());
        if (existing.isEmpty()) {
            Profile created = Profile.createNew(candidate, Instant.now());
            if (created.getAvatarUrl() == null) {
                resolveFallbackAvatar(candidate).ifPresent(created::setAvatarUrl);
            }
            return profilePort.save(created);
        }

        Profile profile = existing.get();
        if (Profile.normalizeBlankToNull(profile.getAvatarUrl()) == null && !profile.isAvatarCleared()) {
            Optional<String> fallbackAvatar = resolveFallbackAvatar(candidate);
            if (fallbackAvatar.isPresent()) {
                profile.setAvatarUrl(fallbackAvatar.get());
                return profilePort.save(profile);
            }
        }
        return profile;
    }

    @Override
    public Profile updateProfile(CandidateIdentity candidate, UpdateProfileCommand command) {
        Profile profile = getOrCreateProfile(candidate);
        String previousAvatarUrl = profile.getAvatarUrl();
        applyBasicFields(profile, command);
        applyJobPreferenceFields(profile, command);
        applyPrivacyFields(profile, command);
        profile.touchUpdatedAt(Instant.now());
        Profile saved = profilePort.save(profile);
        String nextAvatarUrl = saved.getAvatarUrl();
        if (nextAvatarUrl != null && !nextAvatarUrl.equals(previousAvatarUrl)) {
            syncAvatarSafely(candidate, nextAvatarUrl);
        }
        return saved;
    }

    @Override
    public Profile uploadAvatar(CandidateIdentity candidate, FilePayload file) {
        MediaStoragePort storage = MediaStorageSupport.requireConfigured(mediaStoragePort);
        Profile profile = getOrCreateProfile(candidate);

        // Upload before persisting so any storage failure preserves existing avatar state.
        MediaUploadResult uploadResult = storage.uploadImage(file, "avatars/" + candidate.userId());
        String previousPublicId = profile.replaceAvatar(
                uploadResult.secureUrl(), uploadResult.publicId(), Instant.now());

        Profile saved = profilePort.save(profile);
        MediaStorageSupport.deleteSafely(storage, previousPublicId, "image", "previous avatar", log);
        syncAvatarSafely(candidate, saved.getAvatarUrl());
        return saved;
    }

    @Override
    public Profile deleteAvatar(CandidateIdentity candidate) {
        Profile profile = getOrCreateProfile(candidate);
        String previousPublicId = profile.clearAvatar(Instant.now());
        Profile saved = profilePort.save(profile);
        MediaStorageSupport.deleteSafely(mediaStoragePort, previousPublicId, "image", "avatar", log);
        syncAvatarSafely(candidate, null);
        return saved;
    }

    @Override
    public List<String> getSkills(CandidateIdentity candidate) {
        return getOrCreateProfile(candidate).getSkills();
    }

    @Override
    public Profile setSkills(CandidateIdentity candidate, List<String> skills) {
        Profile profile = getOrCreateProfile(candidate);
        profile.replaceSkills(skills, Instant.now());
        return profilePort.save(profile);
    }

    private void applyBasicFields(Profile profile, UpdateProfileCommand cmd) {
        if (cmd.fullName() != null) profile.setFullName(cmd.fullName());
        if (cmd.email() != null) profile.setEmail(cmd.email());
        if (cmd.phone() != null) profile.setPhone(cmd.phone());
        if (cmd.headline() != null) profile.setHeadline(cmd.headline());
        if (cmd.summary() != null) profile.setSummary(cmd.summary());
        if (cmd.location() != null) profile.setLocation(cmd.location());
        if (cmd.avatarUrl() != null) {
            // Ignore blank strings from profile edit forms so an existing uploaded avatar is not wiped out.
            String normalizedAvatarUrl = Profile.normalizeBlankToNull(cmd.avatarUrl());
            if (normalizedAvatarUrl != null) {
                profile.setAvatarUrl(normalizedAvatarUrl);
                profile.setAvatarCleared(false);
            }
        }
        if (cmd.dob() != null) profile.setDob(cmd.dob());
        if (cmd.gender() != null) profile.setGender(cmd.gender());
        if (cmd.address() != null) profile.setAddress(cmd.address());
    }

    private void applyJobPreferenceFields(Profile profile, UpdateProfileCommand cmd) {
        if (cmd.desiredJobTitle() != null) profile.setDesiredJobTitle(cmd.desiredJobTitle());
        if (cmd.minDesiredSalary() != null) profile.setMinDesiredSalary(cmd.minDesiredSalary());
        if (cmd.maxDesiredSalary() != null) profile.setMaxDesiredSalary(cmd.maxDesiredSalary());
        if (cmd.currency() != null) profile.setCurrency(cmd.currency());
        if (cmd.yearsOfExperience() != null) profile.setYearsOfExperience(cmd.yearsOfExperience());
        if (cmd.jobSearchStatus() != null) profile.setJobSearchStatus(cmd.jobSearchStatus());
        if (cmd.desiredIndustries() != null) profile.setDesiredIndustries(Profile.normalizeList(cmd.desiredIndustries()));
        if (cmd.experienceLevel() != null) profile.setExperienceLevel(Profile.normalizeBlankToNull(cmd.experienceLevel()));
        if (cmd.salaryNegotiable() != null) profile.setSalaryNegotiable(cmd.salaryNegotiable());
        profile.updateDesiredLocations(cmd.desiredLocations(), cmd.desiredLocation());
        if (cmd.currentSeniorityLevels() != null) {
            profile.setCurrentSeniorityLevels(Profile.normalizeList(cmd.currentSeniorityLevels()));
        }
        if (cmd.employmentTypes() != null) profile.setEmploymentTypes(Profile.normalizeList(cmd.employmentTypes()));
        if (cmd.workMode() != null) profile.setWorkMode(Profile.normalizeBlankToNull(cmd.workMode()));
        if (cmd.workPreferences() != null) {
            Profile.WorkPreferences prefs = profile.getWorkPreferences();
            if (cmd.workPreferences().hybrid() != null) prefs.setHybrid(cmd.workPreferences().hybrid());
            if (cmd.workPreferences().thirteenthMonthSalary() != null) {
                prefs.setThirteenthMonthSalary(cmd.workPreferences().thirteenthMonthSalary());
            }
            if (cmd.workPreferences().healthInsurance() != null) {
                prefs.setHealthInsurance(cmd.workPreferences().healthInsurance());
            }
        }
    }

    private void applyPrivacyFields(Profile profile, UpdateProfileCommand cmd) {
        Profile.Privacy privacy = profile.getPrivacy();
        if (cmd.searchable() != null) privacy.setSearchable(cmd.searchable());
        if (cmd.showEmail() != null) privacy.setShowEmail(cmd.showEmail());
        if (cmd.showPhone() != null) privacy.setShowPhone(cmd.showPhone());
    }

    private Optional<String> resolveFallbackAvatar(CandidateIdentity candidate) {
        String fromClaims = Profile.normalizeBlankToNull(candidate.avatarUrl());
        if (fromClaims != null) {
            return Optional.of(fromClaims);
        }
        if (authAvatarSyncPort == null || candidate.bearerToken() == null || candidate.bearerToken().isBlank()) {
            return Optional.empty();
        }
        return authAvatarSyncPort.fetchAvatarUrl(candidate.bearerToken());
    }

    private void syncAvatarSafely(CandidateIdentity candidate, String avatarUrl) {
        if (authAvatarSyncPort == null || candidate.bearerToken() == null || candidate.bearerToken().isBlank()) {
            return;
        }
        try {
            authAvatarSyncPort.syncAvatarUrl(candidate.bearerToken(), avatarUrl);
        } catch (Exception ex) {
            log.warn("[AuthAvatarSync] Unexpected error syncing avatarUrl: {}", ex.getMessage());
        }
    }
}
