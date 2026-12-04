package com.searchjob.jobpostingservice.infrastructure.persistence.entity;

import com.searchjob.jobpostingservice.domain.model.WorkMode;
import com.searchjob.jobpostingservice.domain.model.PostStatus;
import com.searchjob.jobpostingservice.domain.model.JobType;
import com.searchjob.jobpostingservice.domain.model.ExperienceLevel;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "job_posts", schema = "jobs")
public class JobPost {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID jobPostId;

    @Column(nullable = false)
    private UUID companyId;

    @Column(name = "is_hot", nullable = false)
    private boolean hot;
    private Instant hotStartedAt;
    private Instant hotUntil;
    private UUID hotGrantId;
    private UUID hotSubscriptionId;


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private JobCategory category;

    @Column(length = 200)
    private String title;

    @Column(columnDefinition = "text")
    private String description;

    @Column(columnDefinition = "text")
    private String requirements;

    @Column(columnDefinition = "text")
    private String benefits;

    @OneToMany(mappedBy = "jobPost", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<JobRequirementSkill> skills = new ArrayList<>();

    private Long salaryMin;

    private Long salaryMax;

    @Column(length = 3)
    private String salaryCurrency = "VND";

    @Enumerated(EnumType.STRING)
    private JobType jobType;

    @Column(name = "is_salary_negotiable", nullable = false)
    private Boolean isSalaryNegotiable = false;

    @Column(columnDefinition = "text")
    private String location;

    @ElementCollection
    @CollectionTable(name = "job_post_locations", schema = "jobs", joinColumns = @JoinColumn(name = "job_post_id"))
    @OrderColumn(name = "position")
    @org.hibernate.annotations.BatchSize(size = 100)
    private List<JobLocation> locations = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    private ExperienceLevel experienceLevel;

    @Enumerated(EnumType.STRING)
    private WorkMode workMode;

    private Integer headCount;

    private Instant deadline;

    @Column(name = "post_status", nullable = false)
    @Enumerated(EnumType.STRING)
    private PostStatus status = PostStatus.DRAFT;

    @Column(name = "view_count", nullable = false)
    private Long viewCount = 0L;

    @Column(name = "application_count", nullable = false)
    private Long applicationCount = 0L;

    private Instant publishedAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted;

    private Instant deletedAt;

    private UUID deletedBy;

    @Column(length = 500)
    private String deleteReason;

    private Instant closedAt;

    @Column(length = 500)
    private String closeReason;

    private UUID reviewedBy;

    private Instant reviewedAt;

    @Column(length = 500)
    private String moderationNote;

    private Instant hiddenAt;

    private UUID hiddenBy;

    @Column(length = 500)
    private String hiddenReason;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    @Version
    @Column(nullable = false)
    private Long version;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public void addSkill(Skill skill) {
        JobRequirementSkill requirement = new JobRequirementSkill();
        requirement.setJobPost(this);
        requirement.setSkill(skill);
        skills.add(requirement);
    }
}
