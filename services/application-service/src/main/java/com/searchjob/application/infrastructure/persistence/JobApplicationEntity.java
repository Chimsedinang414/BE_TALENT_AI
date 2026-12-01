package com.searchjob.application.infrastructure.persistence;

import jakarta.persistence.*;
import com.searchjob.application.domain.ApplicationStatus;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity @Table(name = "applications", schema = "application") @Getter @Setter
public class JobApplicationEntity {
    @Id private UUID id;
    @Column(nullable = false) private UUID jobId;
    @Column(nullable = false) private UUID companyId;
    @Column(nullable = false) private UUID applicantId;
    @Column(nullable = false) private UUID resumeId;
    @Column(nullable = false, length = 1024) private String resumeObjectKey;
    @Column(nullable = false, length = 255) private String resumeFileName;
    @Column(nullable = false, length = 150) private String resumeContentType;
    @Column(nullable = false) private long resumeSizeBytes;
    @Column(nullable = false) private int resumeVersion;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false, columnDefinition = "jsonb") private Map<String, Object> jobSnapshot;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false, columnDefinition = "jsonb") private Map<String, Object> applicantSnapshot;
    @Column(length = 10000) private String coverLetter;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private ApplicationStatus status;
    @Column(nullable = false) private Instant createdAt;
    @Column(nullable = false) private Instant updatedAt;
    @Version @Column(nullable = false) private Long version;
}
