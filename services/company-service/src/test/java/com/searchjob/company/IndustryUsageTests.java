package com.searchjob.company;

import com.searchjob.company.entity.Industry;
import com.searchjob.company.repository.CompanyRepository;
import com.searchjob.company.repository.IndustryRepository;
import com.searchjob.company.service.AuditLogService;
import com.searchjob.company.service.CompanyEventOutbox;
import com.searchjob.company.service.IndustryService;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IndustryUsageTests {
    @Test void keepsUnusedIndustriesAndBatchesCompanyCounts() {
        var industries = mock(IndustryRepository.class);
        var companies = mock(CompanyRepository.class);
        var first = new Industry(); first.setId(1L); first.setName("Technology");
        var second = new Industry(); second.setId(2L); second.setName("Education");
        var usage = mock(CompanyRepository.IndustryUsage.class);
        when(usage.getIndustryId()).thenReturn(1L);
        when(usage.getCompanyCount()).thenReturn(3L);
        when(industries.findAll(any(Sort.class))).thenReturn(List.of(first, second));
        when(companies.countCompaniesByIndustry()).thenReturn(List.of(usage));
        var service = new IndustryService(industries, companies, mock(AuditLogService.class), mock(CompanyEventOutbox.class));
        var rows = service.listAll();
        assertEquals(List.of(3L, 0L), rows.stream().map(row -> row.companyCount()).toList());
        verify(companies, never()).countByIndustryId(anyLong());
        assertEquals(List.of("Technology"), service.listIndustriesInCompanies().stream().map(row -> row.name()).toList());
    }
}
