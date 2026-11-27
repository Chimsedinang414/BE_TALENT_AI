package com.searchjob.jobpostingservice.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class JobLocation {
    @Column(nullable = false) private Long provinceId;
    private Long wardId;
    @Column(length = 500) private String addressLine;
}

