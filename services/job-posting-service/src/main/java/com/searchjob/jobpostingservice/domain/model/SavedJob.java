package com.searchjob.jobpostingservice.domain.model;

import lombok.Getter;
import lombok.Setter;
import java.time.Instant;
import java.util.UUID;

@Getter
@Setter

public class SavedJob {

    private UUID id;

    private UUID userId;

    private JobPost jobPost;

    private Instant createdAt;

}
