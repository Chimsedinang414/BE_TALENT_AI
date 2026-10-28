package com.searchjob.profile.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import java.time.Instant;

@Document("educations")
public class Education {
    @Id public String id;
    @Field("user_id") @Indexed public String userId;
    public String school;
    public String degree;
    @Field("field_of_study") public String fieldOfStudy;
    public String description;
    @Field("start_date") public Instant startDate;
    @Field("end_date") public Instant endDate;
    @Field("is_studying") public boolean isStudying;
}
