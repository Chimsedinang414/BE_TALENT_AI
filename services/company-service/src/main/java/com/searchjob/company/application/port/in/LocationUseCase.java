package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.request.LocationUpsertRequest;
import com.searchjob.company.application.dto.response.LocationResponse;
import com.searchjob.company.application.dto.response.LocationUsageResponse;
import com.searchjob.company.application.model.RequestContext;
import java.util.List;
import java.util.UUID;

public interface LocationUseCase {
    List<LocationResponse> listAll();
    LocationResponse getById(Long id);
    LocationUsageResponse usage(Long id);
    LocationResponse create(LocationUpsertRequest request, UUID adminId, RequestContext context);
    LocationResponse update(Long id, LocationUpsertRequest request, UUID adminId, RequestContext context);
    void delete(Long id, UUID adminId, RequestContext context);
}
