package com.searchjob.profile.adapter.out.persistence.document;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/** MongoDB document mapped to the {@code educations} collection. */
@Document("educations")
public class EducationDocument {

    @Id
    private String id;
    @Field("user_id")
    @Indexed
    private String userId;
    private String school;
    private String degree;
    @Field("field_of_study")
    private String fieldOfStudy;
    private String description;
    @Field("start_date")
    private Instant startDate;
    @Field("end_date")
    private Instant endDate;
    @Field("is_studying")
    private boolean isStudying;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getSchool() { return school; }
    public void setSchool(String school) { this.school = school; }
    public String getDegree() { return degree; }
    public void setDegree(String degree) { this.degree = degree; }
    public String getFieldOfStudy() { return fieldOfStudy; }
    public void setFieldOfStudy(String fieldOfStudy) { this.fieldOfStudy = fieldOfStudy; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Instant getStartDate() { return startDate; }
    public void setStartDate(Instant startDate) { this.startDate = startDate; }
    public Instant getEndDate() { return endDate; }
    public void setEndDate(Instant endDate) { this.endDate = endDate; }
    public boolean isStudying() { return isStudying; }
    public void setStudying(boolean studying) { this.isStudying = studying; }
}
