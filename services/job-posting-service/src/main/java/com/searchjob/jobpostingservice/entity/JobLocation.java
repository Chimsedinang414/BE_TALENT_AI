package com.searchjob.jobpostingservice.entity;

import jakarta.persistence.*;
import lombok.*;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class JobLocation {
    @Column(nullable = false) private Long provinceId;
    private Long districtId;
    private Long wardId;
    @Column(length = 500) private String addressLine;
}


