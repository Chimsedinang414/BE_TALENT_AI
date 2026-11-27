package com.searchjob.jobpostingservice.domain.model;

import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class JobLocation {
     private Long provinceId;
    private Long wardId;
     private String addressLine;
}
