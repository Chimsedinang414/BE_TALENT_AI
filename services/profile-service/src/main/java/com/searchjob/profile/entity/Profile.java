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
    @Field("years_of_experience") public Integer yearsOfExperience;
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
}
