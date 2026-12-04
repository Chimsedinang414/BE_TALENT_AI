package com.searchjob.jobpostingservice.domain.model;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor

public class JobPost {

    private UUID jobPostId;

    private UUID companyId;

    private boolean hot;
    private Instant hotStartedAt;
    private Instant hotUntil;
    private UUID hotGrantId;
    private UUID hotSubscriptionId;


    private JobCategory category;

    private String title;

    private String description;

    private String requirements;

    private String benefits;

    private List<JobRequirementSkill> skills = new ArrayList<>();

    private Long salaryMin;

    private Long salaryMax;

    private String salaryCurrency = "VND";

    private JobType jobType;

    private Boolean isSalaryNegotiable = false;

    private String location;

    private List<JobLocation> locations = new ArrayList<>();

    private ExperienceLevel experienceLevel;

    private WorkMode workMode;

    private Integer headCount;

    private Instant deadline;

    private PostStatus status = PostStatus.DRAFT;

    private Long viewCount = 0L;

    private Long applicationCount = 0L;

    private Instant publishedAt;

    private Instant createdAt;

    private Instant updatedAt;

    private boolean isDeleted;

    private Instant deletedAt;

    private UUID deletedBy;

    private String deleteReason;

    private Instant closedAt;

    private String closeReason;

    private UUID reviewedBy;

    private Instant reviewedAt;

    private String moderationNote;

    private Instant hiddenAt;

    private UUID hiddenBy;

    private String hiddenReason;

    private UUID createdBy;

    private Long version;

    public boolean effectiveHot(Instant now) {
        return hot && hotUntil != null && hotUntil.isAfter(now) && !isDeleted
                && status == PostStatus.ACTIVE && deadline != null && deadline.isAfter(now);
    }

    public void addSkill(Skill skill) {
        JobRequirementSkill requirement = new JobRequirementSkill();
        requirement.setJobPost(this);
        requirement.setSkill(skill);
        skills.add(requirement);
    }
}
