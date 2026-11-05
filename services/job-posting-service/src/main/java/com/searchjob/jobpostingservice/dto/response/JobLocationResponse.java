package com.searchjob.jobpostingservice.dto.response;

import com.searchjob.jobpostingservice.entity.JobPost;
import java.util.List;

public record JobLocationResponse(Long provinceId, Long districtId, Long wardId, String addressLine) {
    public static List<JobLocationResponse> from(JobPost job) {
        return job.getLocations().stream().map(l -> new JobLocationResponse(
                l.getProvinceId(), l.getDistrictId(), l.getWardId(), l.getAddressLine())).toList();
    }
}
