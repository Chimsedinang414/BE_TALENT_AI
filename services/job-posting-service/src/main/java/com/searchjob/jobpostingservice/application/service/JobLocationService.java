package com.searchjob.jobpostingservice.application.service;

import com.searchjob.jobpostingservice.application.command.JobLocationRequest;
import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.port.AdministrativeLocationRepository;
import java.util.*;
import static com.searchjob.jobpostingservice.domain.model.AdministrativeLocation.Type.*;
import static com.searchjob.jobpostingservice.application.service.JobPostService.invalid;

public class JobLocationService implements com.searchjob.jobpostingservice.application.usecase.JobLocationUseCase {
    private final AdministrativeLocationRepository locations;
    public JobLocationService(AdministrativeLocationRepository locations) { this.locations = locations; }
    public record LocationResponse(Long id, String code, String name, AdministrativeLocation.Type type, Long parentId) {
        static LocationResponse from(AdministrativeLocation l) {
            return new LocationResponse(l.getId(), l.getCode(), l.getName(), l.getType(), l.getParentId());
        }
    }
    public List<LocationResponse> children(Long parentId) {
        if (parentId != null && !locations.existsById(parentId)) throw invalid("parentId", "Location does not exist");
        return (parentId == null ? locations.findByParentIdIsNullOrderByNameAscIdAsc()
                : locations.findByParentIdOrderByNameAscIdAsc(parentId)).stream().map(LocationResponse::from).toList();
    }
    public record Resolved(List<JobLocation> locations, String label) {}
    public Resolved resolve(List<JobLocationRequest> requested) {
        var result = new ArrayList<JobLocation>();
        var labels = new ArrayList<String>();
        for (int i = 0; i < requested.size(); i++) {
            var r = requested.get(i);
            String field = "locations[" + i + "]";
            var province = require(r.provinceId(), PROVINCE, field + ".provinceId");
            var ward = r.wardId() == null ? null : require(r.wardId(), WARD, field + ".wardId");
            if (ward != null && !Objects.equals(ward.getParentId(), province.getId()))
                throw invalid(field + ".wardId", "Ward does not belong to selected province");
            String address = r.addressLine() == null || r.addressLine().isBlank() ? null : r.addressLine().strip();
            result.add(new JobLocation(province.getId(), r.wardId(), address));
            var parts = new ArrayList<String>();
            if (address != null) parts.add(address);
            if (ward != null) parts.add(ward.getName());
            parts.add(province.getName());
            labels.add(String.join(", ", parts));
        }
        return new Resolved(result, String.join("; ", labels));
    }
    private AdministrativeLocation require(Long id, AdministrativeLocation.Type type, String field) {
        return locations.findById(id).filter(l -> l.getType() == type)
                .orElseThrow(() -> invalid(field, "Location does not exist or has incorrect type"));
    }
}
