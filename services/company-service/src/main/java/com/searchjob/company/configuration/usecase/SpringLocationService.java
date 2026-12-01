package com.searchjob.company.configuration.usecase;

import com.searchjob.company.application.dto.request.LocationUpsertRequest;
import com.searchjob.company.application.dto.response.LocationResponse;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.LocationManagementRepository;
import com.searchjob.company.application.service.LocationService;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SpringLocationService extends LocationService {
    public SpringLocationService(LocationManagementRepository locations, AuditLogWriter auditLogs) {
        super(locations, auditLogs);
    }

    @Override
    @Transactional
    public LocationResponse create(LocationUpsertRequest request, UUID adminId, RequestContext context) {
        return super.create(request, adminId, context);
    }

    @Override
    @Transactional
    public LocationResponse update(Long id, LocationUpsertRequest request, UUID adminId, RequestContext context) {
        return super.update(id, request, adminId, context);
    }

    @Override
    @Transactional
    public void delete(Long id, UUID adminId, RequestContext context) {
        super.delete(id, adminId, context);
    }
}
