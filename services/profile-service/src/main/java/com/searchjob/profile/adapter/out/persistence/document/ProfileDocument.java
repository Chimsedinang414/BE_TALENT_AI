package com.searchjob.profile.adapter.out.persistence.document;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** MongoDB document mapped to the {@code profiles} collection. */
@Document("profiles")
public class ProfileDocument {

    @Id
    private String id;
    @Field("user_id")
    @Indexed(unique = true)
    private String userId;
    @Field("full_name")
    private String fullName;
    private String email;
    private String phone;
    private String headline;
    private String summary;
    private String location;
    @Field("avatar_url")
    private String avatarUrl;
    @Field("avatar_public_id")
    private String avatarPublicId;
    @Field("avatar_cleared")
    private boolean avatarCleared;
    private Instant dob;
    private String gender;
    private String address;
    @Field("desired_job_title")
    private String desiredJobTitle;
    @Field("min_desired_salary")
    private Long minDesiredSalary;
    @Field("max_desired_salary")
    private Long maxDesiredSalary;
    private String currency = "VND";
    @Field("desired_location")
    private String desiredLocation;
    @Field("desired_locations")
    private List<String> desiredLocations = new ArrayList<>();
    @Field("years_of_experience")
    private Integer yearsOfExperience;
    @Field("experience_level")
    private String experienceLevel;
    @Field("desired_industries")
    private List<String> desiredIndustries = new ArrayList<>();
    @Field("salary_negotiable")
    private boolean salaryNegotiable;
    @Field("current_seniority_levels")
    private List<String> currentSeniorityLevels = new ArrayList<>();
    @Field("employment_types")
    private List<String> employmentTypes = new ArrayList<>();
    @Field("work_mode")
    private String workMode;
    @Field("work_preferences")
    private WorkPreferencesDocument workPreferences = new WorkPreferencesDocument();
    @Field("job_search_status")
    private String jobSearchStatus;
    private PrivacyDocument privacy = new PrivacyDocument();
    private List<String> skills = new ArrayList<>();
    @Field("created_at")
    private Instant createdAt;
    @Field("updated_at")
    private Instant updatedAt;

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
    public void setDesiredLocations(List<String> desiredLocations) { this.desiredLocations = desiredLocations; }
    public Integer getYearsOfExperience() { return yearsOfExperience; }
    public void setYearsOfExperience(Integer yearsOfExperience) { this.yearsOfExperience = yearsOfExperience; }
    public String getExperienceLevel() { return experienceLevel; }
    public void setExperienceLevel(String experienceLevel) { this.experienceLevel = experienceLevel; }
    public List<String> getDesiredIndustries() { return desiredIndustries; }
    public void setDesiredIndustries(List<String> desiredIndustries) { this.desiredIndustries = desiredIndustries; }
    public boolean isSalaryNegotiable() { return salaryNegotiable; }
    public void setSalaryNegotiable(boolean salaryNegotiable) { this.salaryNegotiable = salaryNegotiable; }
    public List<String> getCurrentSeniorityLevels() { return currentSeniorityLevels; }
    public void setCurrentSeniorityLevels(List<String> currentSeniorityLevels) { this.currentSeniorityLevels = currentSeniorityLevels; }
    public List<String> getEmploymentTypes() { return employmentTypes; }
    public void setEmploymentTypes(List<String> employmentTypes) { this.employmentTypes = employmentTypes; }
    public String getWorkMode() { return workMode; }
    public void setWorkMode(String workMode) { this.workMode = workMode; }
    public WorkPreferencesDocument getWorkPreferences() { return workPreferences; }
    public void setWorkPreferences(WorkPreferencesDocument workPreferences) { this.workPreferences = workPreferences; }
    public String getJobSearchStatus() { return jobSearchStatus; }
    public void setJobSearchStatus(String jobSearchStatus) { this.jobSearchStatus = jobSearchStatus; }
    public PrivacyDocument getPrivacy() { return privacy; }
    public void setPrivacy(PrivacyDocument privacy) { this.privacy = privacy; }
    public List<String> getSkills() { return skills; }
    public void setSkills(List<String> skills) { this.skills = skills; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public static class PrivacyDocument {
        @Field("is_searchable")
        private boolean isSearchable = true;
        @Field("show_email")
        private boolean showEmail;
        @Field("show_phone")
        private boolean showPhone;

        public boolean isSearchable() { return isSearchable; }
        public void setSearchable(boolean searchable) { this.isSearchable = searchable; }
        public boolean isShowEmail() { return showEmail; }
        public void setShowEmail(boolean showEmail) { this.showEmail = showEmail; }
        public boolean isShowPhone() { return showPhone; }
        public void setShowPhone(boolean showPhone) { this.showPhone = showPhone; }
    }

    public static class WorkPreferencesDocument {
        private boolean hybrid;
        @Field("thirteenth_month_salary")
        private boolean thirteenthMonthSalary;
        @Field("health_insurance")
        private boolean healthInsurance;

        public boolean isHybrid() { return hybrid; }
        public void setHybrid(boolean hybrid) { this.hybrid = hybrid; }
        public boolean isThirteenthMonthSalary() { return thirteenthMonthSalary; }
        public void setThirteenthMonthSalary(boolean thirteenthMonthSalary) { this.thirteenthMonthSalary = thirteenthMonthSalary; }
        public boolean isHealthInsurance() { return healthInsurance; }
        public void setHealthInsurance(boolean healthInsurance) { this.healthInsurance = healthInsurance; }
    }
}
