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
