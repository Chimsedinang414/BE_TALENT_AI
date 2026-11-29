package com.searchjob.company.service;

import com.searchjob.company.dto.request.IndustryUpsertRequest;
import com.searchjob.company.dto.response.IndustryResponse;
import com.searchjob.company.entity.Industry;
import com.searchjob.company.exception.CompanyException;
import com.searchjob.company.repository.CompanyRepository;
import com.searchjob.company.repository.IndustryRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class IndustryService {

    private final IndustryRepository industryRepository;
    private final CompanyRepository companyRepository;
    private final AuditLogService auditLogService;
    private final CompanyEventOutbox eventOutbox;

    public IndustryService(IndustryRepository industryRepository,
                           CompanyRepository companyRepository,
                           AuditLogService auditLogService, CompanyEventOutbox eventOutbox) {
        this.industryRepository = industryRepository;
        this.companyRepository = companyRepository;
        this.auditLogService = auditLogService;
        this.eventOutbox = eventOutbox;
    }

    public List<IndustryResponse> listAll() {
        var counts = companyRepository.countCompaniesByIndustry().stream()
                .collect(Collectors.toMap(CompanyRepository.IndustryUsage::getIndustryId,
                        CompanyRepository.IndustryUsage::getCompanyCount));
        return industryRepository.findAll(Sort.by(Sort.Direction.ASC, "name", "id"))
                .stream()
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
                .orElseThrow(() -> new CompanyException(HttpStatus.NOT_FOUND, "INDUSTRY_NOT_FOUND", "Không tìm thấy ngành nghề với ID: " + id));
        return toResponseWithCount(industry);
    }

    @Transactional
    public IndustryResponse create(IndustryUpsertRequest request, UUID adminId, HttpServletRequest servletRequest) {
        String trimmedName = request.name().trim();
        if (industryRepository.existsByNameIgnoreCase(trimmedName)) {
            throw new CompanyException(HttpStatus.CONFLICT, "INDUSTRY_ALREADY_EXISTS", "Ngành nghề '" + trimmedName + "' đã tồn tại");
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

    @Transactional
    public IndustryResponse update(Long id, IndustryUpsertRequest request, UUID adminId, HttpServletRequest servletRequest) {
        Industry industry = industryRepository.findById(id)
                .orElseThrow(() -> new CompanyException(HttpStatus.NOT_FOUND, "INDUSTRY_NOT_FOUND", "Không tìm thấy ngành nghề với ID: " + id));

        String trimmedName = request.name().trim();
        if (industryRepository.existsByNameIgnoreCaseAndIdNot(trimmedName, id)) {
            throw new CompanyException(HttpStatus.CONFLICT, "INDUSTRY_ALREADY_EXISTS", "Tên ngành nghề '" + trimmedName + "' đã được sử dụng bởi bản ghi khác");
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

    @Transactional
    public void delete(Long id, UUID adminId, HttpServletRequest servletRequest) {
        Industry industry = industryRepository.findById(id)
                .orElseThrow(() -> new CompanyException(HttpStatus.NOT_FOUND, "INDUSTRY_NOT_FOUND", "Không tìm thấy ngành nghề với ID: " + id));

        if (companyRepository.existsByIndustryId(id)) {
            long count = companyRepository.countByIndustryId(id);
            throw new CompanyException(
                    HttpStatus.CONFLICT,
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
