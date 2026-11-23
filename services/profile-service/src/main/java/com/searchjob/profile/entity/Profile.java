package com.searchjob.profile.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document("profiles")
public class Profile {
    @Id public String id;
    @Field("user_id") @Indexed(unique = true) public String userId;
    @Field("full_name") public String fullName;
    public String email;
    public String phone;
    public String headline;
    public String summary;
    public String location;
    @Field("avatar_url") public String avatarUrl;
    @Field("avatar_public_id") public String avatarPublicId;

    // Các trường thông tin bổ sung từ thiết kế ứng viên
    public Instant dob;
    public String gender;
    public String address;

    @Field("desired_job_title") public String desiredJobTitle;
    @Field("min_desired_salary") public Long minDesiredSalary;
    @Field("max_desired_salary") public Long maxDesiredSalary;
    public String currency = "VND";
    @Field("desired_location") public String desiredLocation;
    @Field("desired_locations") public List<String> desiredLocations = new ArrayList<>();
    @Field("years_of_experience") public Integer yearsOfExperience;
    @Field("experience_level") public String experienceLevel;
    @Field("desired_industries") public List<String> desiredIndustries = new ArrayList<>();
    @Field("salary_negotiable") public boolean salaryNegotiable;
    @Field("current_seniority_levels") public List<String> currentSeniorityLevels = new ArrayList<>();
    @Field("employment_types") public List<String> employmentTypes = new ArrayList<>();
    @Field("work_mode") public String workMode;
    @Field("work_preferences") public WorkPreferences workPreferences = new WorkPreferences();
    @Field("job_search_status") public String jobSearchStatus;

    public Privacy privacy = new Privacy();
    public List<String> skills = new ArrayList<>();
    @Field("created_at") public Instant createdAt;
    @Field("updated_at") public Instant updatedAt;

    public static class Privacy {
        @Field("is_searchable") public boolean isSearchable = true;
        @Field("show_email") public boolean showEmail;
        @Field("show_phone") public boolean showPhone;
    }

    public static class WorkPreferences {
        public boolean hybrid;
        @Field("thirteenth_month_salary") public boolean thirteenthMonthSalary;
        @Field("health_insurance") public boolean healthInsurance;
    }
}
