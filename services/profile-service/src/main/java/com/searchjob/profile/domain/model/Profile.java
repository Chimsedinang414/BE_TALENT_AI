package com.searchjob.profile.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure domain aggregate representing a candidate's profile and job preferences.
 */
public class Profile {

    private String id;
    private String userId;
    private String fullName;
    private String email;
    private String phone;
    private String headline;
    private String summary;
    private String location;
    private String avatarUrl;
    private String avatarPublicId;
    private boolean avatarCleared;
    private Instant dob;
    private String gender;
    private String address;
    private String desiredJobTitle;
    private Long minDesiredSalary;
    private Long maxDesiredSalary;
    private String currency = "VND";
    private String desiredLocation;
    private List<String> desiredLocations = new ArrayList<>();
    private Integer yearsOfExperience;
    private String experienceLevel;
    private List<String> desiredIndustries = new ArrayList<>();
    private boolean salaryNegotiable;
    private List<String> currentSeniorityLevels = new ArrayList<>();
    private List<String> employmentTypes = new ArrayList<>();
    private String workMode;
    private WorkPreferences workPreferences = new WorkPreferences();
    private String jobSearchStatus;
    private Privacy privacy = new Privacy();
    private List<String> skills = new ArrayList<>();
    private Instant createdAt;
    private Instant updatedAt;

    public Profile() {
    }

    public static Profile createNew(CandidateIdentity candidate, Instant now) {
        Profile profile = new Profile();
        profile.userId = candidate.userId();
        profile.email = candidate.email();
        profile.fullName = candidate.displayName();
        profile.avatarUrl = normalizeBlankToNull(candidate.avatarUrl());
        profile.createdAt = now;
        profile.updatedAt = now;
        return profile;
    }

    public void replaceSkills(List<String> rawSkills, Instant now) {
        this.skills = normalizeList(rawSkills);
        this.updatedAt = now;
    }

    public String replaceAvatar(String newAvatarUrl, String newAvatarPublicId, Instant now) {
        String previousPublicId = this.avatarPublicId;
        this.avatarUrl = newAvatarUrl;
        this.avatarPublicId = newAvatarPublicId;
        this.avatarCleared = false;
        this.updatedAt = now;
        return previousPublicId;
    }

    public String clearAvatar(Instant now) {
        String previousPublicId = this.avatarPublicId;
        this.avatarUrl = null;
        this.avatarPublicId = null;
        this.avatarCleared = true;
        this.updatedAt = now;
        return previousPublicId;
    }

    public void touchUpdatedAt(Instant now) {
        this.updatedAt = now;
    }

    public void updateDesiredLocations(List<String> rawDesiredLocations, String legacyDesiredLocation) {
        if (rawDesiredLocations != null) {
            this.desiredLocations = normalizeList(rawDesiredLocations);
            this.desiredLocation = this.desiredLocations.isEmpty() ? null : this.desiredLocations.get(0);
        } else if (legacyDesiredLocation != null) {
            this.desiredLocations = normalizeList(List.of(legacyDesiredLocation));
            this.desiredLocation = this.desiredLocations.isEmpty() ? null : this.desiredLocations.get(0);
        }
    }

    public static List<String> normalizeList(List<String> values) {
        if (values == null) {
            return new ArrayList<>();
        }
        return new ArrayList<>(values.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(value -> !value.isBlank())
                .distinct()
                .toList());
    }

    public static String normalizeBlankToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getHeadline() { return headline; }
    public void setHeadline(String headline) { this.headline = headline; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
    public String getAvatarPublicId() { return avatarPublicId; }
    public void setAvatarPublicId(String avatarPublicId) { this.avatarPublicId = avatarPublicId; }
    public boolean isAvatarCleared() { return avatarCleared; }
    public void setAvatarCleared(boolean avatarCleared) { this.avatarCleared = avatarCleared; }
    public Instant getDob() { return dob; }
    public void setDob(Instant dob) { this.dob = dob; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getDesiredJobTitle() { return desiredJobTitle; }
    public void setDesiredJobTitle(String desiredJobTitle) { this.desiredJobTitle = desiredJobTitle; }
    public Long getMinDesiredSalary() { return minDesiredSalary; }
    public void setMinDesiredSalary(Long minDesiredSalary) { this.minDesiredSalary = minDesiredSalary; }
    public Long getMaxDesiredSalary() { return maxDesiredSalary; }
    public void setMaxDesiredSalary(Long maxDesiredSalary) { this.maxDesiredSalary = maxDesiredSalary; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getDesiredLocation() { return desiredLocation; }
    public void setDesiredLocation(String desiredLocation) { this.desiredLocation = desiredLocation; }
    public List<String> getDesiredLocations() { return desiredLocations; }
    public void setDesiredLocations(List<String> desiredLocations) {
        this.desiredLocations = desiredLocations != null ? desiredLocations : new ArrayList<>();
    }
    public Integer getYearsOfExperience() { return yearsOfExperience; }
    public void setYearsOfExperience(Integer yearsOfExperience) { this.yearsOfExperience = yearsOfExperience; }
    public String getExperienceLevel() { return experienceLevel; }
    public void setExperienceLevel(String experienceLevel) { this.experienceLevel = experienceLevel; }
    public List<String> getDesiredIndustries() { return desiredIndustries; }
    public void setDesiredIndustries(List<String> desiredIndustries) {
        this.desiredIndustries = desiredIndustries != null ? desiredIndustries : new ArrayList<>();
    }
    public boolean isSalaryNegotiable() { return salaryNegotiable; }
    public void setSalaryNegotiable(boolean salaryNegotiable) { this.salaryNegotiable = salaryNegotiable; }
    public List<String> getCurrentSeniorityLevels() { return currentSeniorityLevels; }
    public void setCurrentSeniorityLevels(List<String> currentSeniorityLevels) {
        this.currentSeniorityLevels = currentSeniorityLevels != null ? currentSeniorityLevels : new ArrayList<>();
    }
    public List<String> getEmploymentTypes() { return employmentTypes; }
    public void setEmploymentTypes(List<String> employmentTypes) {
        this.employmentTypes = employmentTypes != null ? employmentTypes : new ArrayList<>();
    }
    public String getWorkMode() { return workMode; }
    public void setWorkMode(String workMode) { this.workMode = workMode; }
    public WorkPreferences getWorkPreferences() {
        if (workPreferences == null) {
            workPreferences = new WorkPreferences();
        }
        return workPreferences;
    }
    public void setWorkPreferences(WorkPreferences workPreferences) {
        this.workPreferences = workPreferences != null ? workPreferences : new WorkPreferences();
    }
    public String getJobSearchStatus() { return jobSearchStatus; }
    public void setJobSearchStatus(String jobSearchStatus) { this.jobSearchStatus = jobSearchStatus; }
    public Privacy getPrivacy() {
        if (privacy == null) {
            privacy = new Privacy();
        }
        return privacy;
    }
    public void setPrivacy(Privacy privacy) {
        this.privacy = privacy != null ? privacy : new Privacy();
    }
    public List<String> getSkills() { return skills; }
    public void setSkills(List<String> skills) {
        this.skills = skills != null ? skills : new ArrayList<>();
    }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    /** Candidate profile visibility preferences. */
    public static class Privacy {
        private boolean isSearchable = true;
        private boolean showEmail;
        private boolean showPhone;

        public Privacy() {
        }

        public Privacy(boolean isSearchable, boolean showEmail, boolean showPhone) {
            this.isSearchable = isSearchable;
            this.showEmail = showEmail;
            this.showPhone = showPhone;
        }

        public boolean isSearchable() { return isSearchable; }
        public void setSearchable(boolean searchable) { this.isSearchable = searchable; }
        public boolean isShowEmail() { return showEmail; }
        public void setShowEmail(boolean showEmail) { this.showEmail = showEmail; }
        public boolean isShowPhone() { return showPhone; }
        public void setShowPhone(boolean showPhone) { this.showPhone = showPhone; }
    }

    /** Desired workplace benefits and hybrid preference. */
    public static class WorkPreferences {
        private boolean hybrid;
        private boolean thirteenthMonthSalary;
        private boolean healthInsurance;

        public WorkPreferences() {
        }

        public WorkPreferences(boolean hybrid, boolean thirteenthMonthSalary, boolean healthInsurance) {
            this.hybrid = hybrid;
            this.thirteenthMonthSalary = thirteenthMonthSalary;
            this.healthInsurance = healthInsurance;
        }

        public boolean isHybrid() { return hybrid; }
        public void setHybrid(boolean hybrid) { this.hybrid = hybrid; }
        public boolean isThirteenthMonthSalary() { return thirteenthMonthSalary; }
        public void setThirteenthMonthSalary(boolean thirteenthMonthSalary) {
            this.thirteenthMonthSalary = thirteenthMonthSalary;
        }
        public boolean isHealthInsurance() { return healthInsurance; }
        public void setHealthInsurance(boolean healthInsurance) { this.healthInsurance = healthInsurance; }
    }
}
