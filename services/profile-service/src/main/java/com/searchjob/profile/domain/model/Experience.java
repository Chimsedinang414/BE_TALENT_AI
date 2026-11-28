package com.searchjob.profile.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Pure domain entity representing a work experience entry on a candidate profile.
 */
public class Experience {

    private String id;
    private String userId;
    private String company;
    private String title;
    private String location;
    private String description;
    private Instant startDate;
    private Instant endDate;
    private boolean current;

    public Experience() {
    }

    public static Experience create(String userId, String company, String title, String location,
                                    String description, Instant startDate, Instant endDate, boolean current) {
        Experience experience = new Experience();
        experience.id = UUID.randomUUID().toString();
        experience.userId = userId;
        experience.update(company, title, location, description, startDate, endDate, current);
        return experience;
    }

    public void update(String company, String title, String location,
                       String description, Instant startDate, Instant endDate, boolean current) {
        this.company = company;
        this.title = title;
        this.location = location;
        this.description = description;
        this.startDate = startDate;
        this.endDate = endDate;
        this.current = current;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getCompany() { return company; }
    public void setCompany(String company) { this.company = company; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Instant getStartDate() { return startDate; }
    public void setStartDate(Instant startDate) { this.startDate = startDate; }
    public Instant getEndDate() { return endDate; }
    public void setEndDate(Instant endDate) { this.endDate = endDate; }
    public boolean isCurrent() { return current; }
    public void setCurrent(boolean current) { this.current = current; }
}
