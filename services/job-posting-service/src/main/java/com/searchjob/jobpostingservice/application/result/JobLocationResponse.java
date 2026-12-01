package com.searchjob.jobpostingservice.application.result;

import com.searchjob.jobpostingservice.domain.model.JobPost;
import java.io.Serializable;
import java.util.List;

public record JobLocationResponse(Long provinceId, Long wardId, String addressLine) implements Serializable {
    public static List<JobLocationResponse> from(JobPost job) {
        return job.getLocations().stream().map(l -> new JobLocationResponse(
                l.getProvinceId(), l.getWardId(), l.getAddressLine())).toList();
    }
}
