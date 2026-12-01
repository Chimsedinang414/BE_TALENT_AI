package com.searchjob.company.application.service;

import com.searchjob.company.application.dto.request.LocationUpsertRequest;
import com.searchjob.company.application.dto.response.LocationResponse;
import com.searchjob.company.application.dto.response.LocationUsageResponse;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.port.in.LocationUseCase;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.LocationManagementRepository;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.Location;
import java.util.List;
import java.util.UUID;

public class LocationService implements LocationUseCase {
    private final LocationManagementRepository locations;
    private final AuditLogWriter auditLogs;

    public LocationService(LocationManagementRepository locations, AuditLogWriter auditLogs) {
        this.locations = locations;
        this.auditLogs = auditLogs;
    }

    public List<LocationResponse> listAll() {
        return locations.findAll(List.of("name", "id")).stream().map(LocationService::response).toList();
    }

    public LocationResponse getById(Long id) {
        return response(require(id, false));
    }

    public LocationUsageResponse usage(Long id) {
        require(id, false);
        long count = locations.countCompanies(id);
        return new LocationUsageResponse(id, count > 0, count);
    }

    public LocationResponse create(LocationUpsertRequest request, UUID adminId, RequestContext context) {
        Location location = new Location();
        apply(location, request);
        Location saved = locations.saveAndFlush(location);
        LocationResponse result = response(saved);
        record(adminId, "CREATE_LOCATION", saved.getId(), null, result, context);
        return result;
    }

    public LocationResponse update(Long id, LocationUpsertRequest request, UUID adminId, RequestContext context) {
        Location location = require(id, true);
        LocationResponse previous = response(location);
        apply(location, request);
        Location saved = locations.saveAndFlush(location);
        LocationResponse result = response(saved);
        record(adminId, "UPDATE_LOCATION", id, previous, result, context);
        return result;
    }

    public void delete(Long id, UUID adminId, RequestContext context) {
        Location location = require(id, true);
        long count = locations.countCompanies(id);
        if (count > 0) {
            throw new CompanyException(FailureType.CONFLICT, "LOCATION_IN_USE",
                    "Cannot delete location: " + count + " companies still reference it");
        }
        locations.deleteAndFlush(location);
        record(adminId, "DELETE_LOCATION", id, response(location), null, context);
    }

    private void apply(Location location, LocationUpsertRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        String region = request.region() == null ? null : request.region().trim();
        if (name.isBlank() || name.length() > 255 || (region != null && region.length() > 100)) {
            throw new CompanyException(FailureType.BAD_REQUEST, "VALIDATION_FAILED",
                    "Name must contain 1 to 255 characters; region must not exceed 100 characters");
        }
        if (locations.existsByNormalizedName(name, location.getId())) {
            throw new CompanyException(FailureType.CONFLICT, "LOCATION_ALREADY_EXISTS",
                    "A location with this name already exists");
        }
        location.setName(name);
        location.setRegion(region == null || region.isBlank() ? null : region);
    }

    private Location require(Long id, boolean lock) {
        if (id == null || id <= 0) {
            throw new CompanyException(FailureType.BAD_REQUEST, "VALIDATION_FAILED", "Location ID must be positive");
        }
        return (lock ? locations.findByIdForUpdate(id) : locations.findById(id))
                .orElseThrow(() -> CompanyException.notFound("LOCATION_NOT_FOUND", "Location not found"));
    }

    private void record(UUID adminId, String action, Long id, Object before, Object after, RequestContext context) {
        auditLogs.record(adminId, "ROLE_ADMIN", action, "LOCATION", id.toString(),
                action + ": " + id, before, after, context);
    }

    private static LocationResponse response(Location location) {
        return new LocationResponse(location.getId(), location.getName(), location.getRegion());
    }
}
