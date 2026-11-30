package com.searchjob.jobpostingservice.application.port;

import java.util.UUID;
import java.util.List;

public interface CompanyPort {
    record Company(UUID id, String verificationStatus, String status, String name) {
        public Company(UUID id, String verificationStatus) { this(id, verificationStatus, "ACTIVE", null); }
        public Company(UUID id, String verificationStatus, String name) { this(id, verificationStatus, "ACTIVE", name); }
    }
    record Industry(Long id, String name) {}
    Company getOwn(String authorization);
    Company getPublic(UUID id);
    Industry getIndustry(Long id);
    List<Industry> getIndustries();
}
