package com.searchjob.company.application.service;

import com.searchjob.company.application.dto.request.IndustryUpsertRequest;
import com.searchjob.company.application.dto.response.IndustryResponse;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.port.in.IndustryUseCase;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.CompanyEvents;
import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.application.port.out.IndustryRepository;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.Industry;
import java.util.List;
import java.util.UUID;

public class IndustryService implements IndustryUseCase {

    private final IndustryRepository industryRepository;
    private final CompanyCommandStore companyRepository;
    private final AuditLogWriter auditLogService;
    private final CompanyEvents eventOutbox;

    public IndustryService(IndustryRepository industryRepository,
                           CompanyCommandStore companyRepository,
                           AuditLogWriter auditLogService, CompanyEvents eventOutbox) {
        this.industryRepository = industryRepository;
        this.companyRepository = companyRepository;
        this.auditLogService = auditLogService;
        this.eventOutbox = eventOutbox;
    }

    public List<IndustryResponse> listAll() {
        var counts = companyRepository.countCompaniesByIndustry();
        return industryRepository.findAll(List.of("name", "id")).stream()
                .map(industry -> new IndustryResponse(industry.getId(), industry.getName(),
                        industry.getDescription(), counts.getOrDefault(industry.getId(), 0L)))
                .toList();
    }

    public List<IndustryResponse> listIndustriesInCompanies() {
        return listAll().stream()
                .filter(res -> res.companyCount() != null && res.companyCount() > 0)
                .toList();
    }

    public IndustryResponse getById(Long id) {
        Industry industry = industryRepository.findById(id)
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "INDUSTRY_NOT_FOUND", "Không tìm thấy ngành nghề với ID: " + id));
        return toResponseWithCount(industry);
    }

    public IndustryResponse create(IndustryUpsertRequest request, UUID adminId, RequestContext servletRequest) {
        String trimmedName = request.name().trim();
        if (industryRepository.existsByNameIgnoreCase(trimmedName)) {
            throw new CompanyException(FailureType.CONFLICT, "INDUSTRY_ALREADY_EXISTS", "Ngành nghề '" + trimmedName + "' đã tồn tại");
        }

        Industry industry = new Industry();
        industry.setName(trimmedName);
        industry.setDescription(request.description() != null ? request.description().trim() : null);

        Industry saved = industryRepository.save(industry);

        auditLogService.record(
                adminId,
                "ROLE_ADMIN",
                "CREATE_INDUSTRY",
                "INDUSTRY",
                saved.getId().toString(),
                "Tạo ngành nghề mới: " + saved.getName(),
                null,
                saved,
                servletRequest
        );

        return toResponseWithCount(saved);
    }

    public IndustryResponse update(Long id, IndustryUpsertRequest request, UUID adminId, RequestContext servletRequest) {
        Industry industry = industryRepository.findById(id)
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "INDUSTRY_NOT_FOUND", "Không tìm thấy ngành nghề với ID: " + id));

        String trimmedName = request.name().trim();
        if (industryRepository.existsByNameIgnoreCaseAndIdNot(trimmedName, id)) {
            throw new CompanyException(FailureType.CONFLICT, "INDUSTRY_ALREADY_EXISTS", "Tên ngành nghề '" + trimmedName + "' đã được sử dụng bởi bản ghi khác");
        }

        String oldState = "name=" + industry.getName() + ", desc=" + industry.getDescription();

        industry.setName(trimmedName);
        industry.setDescription(request.description() != null ? request.description().trim() : null);

        Industry saved = industryRepository.save(industry);
        String newState = "name=" + saved.getName() + ", desc=" + saved.getDescription();

        auditLogService.record(
                adminId,
                "ROLE_ADMIN",
                "UPDATE_INDUSTRY",
                "INDUSTRY",
                saved.getId().toString(),
                "Cập nhật ngành nghề: " + saved.getName(),
                oldState,
                newState,
                servletRequest
        );

        return toResponseWithCount(saved);
    }

    public void delete(Long id, UUID adminId, RequestContext servletRequest) {
        Industry industry = industryRepository.findById(id)
                .orElseThrow(() -> new CompanyException(FailureType.NOT_FOUND, "INDUSTRY_NOT_FOUND", "Không tìm thấy ngành nghề với ID: " + id));

        if (companyRepository.existsByIndustryId(id)) {
            long count = companyRepository.countByIndustryId(id);
            throw new CompanyException(
                    FailureType.CONFLICT,
                    "INDUSTRY_IN_USE",
                    "Không thể xóa ngành nghề '" + industry.getName() + "' vì đang có " + count + " doanh nghiệp liên kết"
            );
        }

        String oldState = "id=" + industry.getId() + ", name=" + industry.getName();
        industryRepository.delete(industry);
        eventOutbox.recordIndustryDeleted(id);

        auditLogService.record(
                adminId,
                "ROLE_ADMIN",
                "DELETE_INDUSTRY",
                "INDUSTRY",
                id.toString(),
                "Xóa ngành nghề: " + industry.getName(),
                oldState,
                null,
                servletRequest
        );
    }

    private IndustryResponse toResponseWithCount(Industry industry) {
        long count = companyRepository.countByIndustryId(industry.getId());
        return new IndustryResponse(industry.getId(), industry.getName(), industry.getDescription(), count);
    }
}
