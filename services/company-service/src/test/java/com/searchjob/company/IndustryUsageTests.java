package com.searchjob.company;

import com.searchjob.company.domain.model.Industry;
import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.application.port.out.IndustryRepository;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.CompanyEvents;
import com.searchjob.company.application.service.IndustryService;
import org.junit.jupiter.api.Test;
import java.util.Map;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IndustryUsageTests {
    @Test void keepsUnusedIndustriesAndBatchesCompanyCounts() {
        var industries = mock(IndustryRepository.class);
        var companies = mock(CompanyCommandStore.class);
        var first = new Industry(); first.setId(1L); first.setName("Technology");
        var second = new Industry(); second.setId(2L); second.setName("Education");
        when(industries.findAll(anyList())).thenReturn(List.of(first, second));
        when(companies.countCompaniesByIndustry()).thenReturn(Map.of(1L, 3L));
        var service = new IndustryService(industries, companies, mock(AuditLogWriter.class), mock(CompanyEvents.class));
        var rows = service.listAll();
        assertEquals(List.of(3L, 0L), rows.stream().map(row -> row.companyCount()).toList());
        verify(companies, never()).countByIndustryId(anyLong());
        assertEquals(List.of("Technology"), service.listIndustriesInCompanies().stream().map(row -> row.name()).toList());
    }
}
