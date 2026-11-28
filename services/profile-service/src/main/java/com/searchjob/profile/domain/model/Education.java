package com.searchjob.profile.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Pure domain entity representing an education entry on a candidate profile.
 */
public class Education {

    private String id;
    private String userId;
    private String school;
    private String degree;
    private String fieldOfStudy;
    private String description;
    private Instant startDate;
    private Instant endDate;
    private boolean isStudying;

    public Education() {
    }

    public static Education create(String userId, String school, String degree, String fieldOfStudy,
                                   String description, Instant startDate, Instant endDate, boolean isStudying) {
        Education education = new Education();
        education.id = UUID.randomUUID().toString();
        education.userId = userId;
        education.update(school, degree, fieldOfStudy, description, startDate, endDate, isStudying);
        return education;
    }

    public void update(String school, String degree, String fieldOfStudy,
                       String description, Instant startDate, Instant endDate, boolean isStudying) {
        this.school = school;
        this.degree = degree;
        this.fieldOfStudy = fieldOfStudy;
        this.description = description;
        this.startDate = startDate;
        this.endDate = endDate;
        this.isStudying = isStudying;
    }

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
