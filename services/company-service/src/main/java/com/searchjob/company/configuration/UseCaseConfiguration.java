package com.searchjob.company.configuration;

import com.searchjob.company.application.service.CompanyService;
import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.application.port.out.ImageStorage;
import com.searchjob.company.application.port.out.Transactions;
import com.searchjob.company.application.service.CompanyImageService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class UseCaseConfiguration {
    @Bean
    public CompanyImageService companyImageService(CompanyCommandStore companies, CompanyService companyService,
            ImageStorage uploads, Transactions transactions) {
        return new CompanyImageService(companies, companyService, uploads, transactions);
    }
}
