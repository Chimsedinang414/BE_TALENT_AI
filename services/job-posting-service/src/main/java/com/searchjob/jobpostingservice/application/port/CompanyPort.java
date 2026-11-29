package com.searchjob.jobpostingservice.application.port;

import java.util.UUID;
import java.util.List;

public interface CompanyPort {
    record Company(UUID id, String verificationStatus, String name) {
        public Company(UUID id, String verificationStatus) { this(id, verificationStatus, null); }
    }
    record Industry(Long id, String name) {}
    Company getOwn(String authorization);
    Company getPublic(UUID id);
    Industry getIndustry(Long id);
    List<Industry> getIndustries();
}
