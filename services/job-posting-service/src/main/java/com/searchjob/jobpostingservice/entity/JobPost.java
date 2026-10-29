package com.searchjob.jobpostingservice.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "job_posts", schema = "job_posting")
public class JobPost {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID jobPostId;

    @Column(nullable = false)
    private UUID companyId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", nullable = false)
    private JobCategory category;

    private String title;

    private String description;

    private String requirements;

    private String benefits;

    @OneToMany
    private JobRequirementSkill skills;

    private Integer salary;

    private String salaryCurrency;

    @Enumerated(EnumType.STRING)
    private JobType jobType;

    private Boolean isSalaryNegotiable;// luong theo thỏa thuận

    @Enumerated(EnumType.STRING)
    private WorkMode workMode;

    private Integer headCount;

    private LocalDateTime deadline;

    @Column(name = "post_status")
    @Enumerated(EnumType.STRING)
    private PostStatus status;

    @Column(name = "view_count")
    private Long viewCount;

    @Column(name = "application_count")
    private Long applicationCount;

    private LocalDateTime publishedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private boolean isDeleted;

    private LocalDateTime deletedAt;






}
