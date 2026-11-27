package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.request.IndustryUpsertRequest;
import com.searchjob.company.application.dto.response.IndustryResponse;
import com.searchjob.company.application.model.RequestContext;
import java.util.List;
import java.util.UUID;

public interface IndustryUseCase {
    List<IndustryResponse> listAll();
    List<IndustryResponse> listIndustriesInCompanies();
    IndustryResponse getById(Long id);
    IndustryResponse create(IndustryUpsertRequest request, UUID adminId, RequestContext servletRequest);
    IndustryResponse update(Long id, IndustryUpsertRequest request, UUID adminId, RequestContext servletRequest);
    void delete(Long id, UUID adminId, RequestContext servletRequest);
}
