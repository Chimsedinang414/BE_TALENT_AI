package com.searchjob.company.domain.model;

import java.time.Instant;
import java.util.UUID;

public class Company {
    private UUID id;
    private Long version;
    private String name;
    private UUID userId;
    private VerificationStatus verificationStatus = VerificationStatus.UNVERIFIED;
    private CompanyStatus status = CompanyStatus.ACTIVE;
    private Instant suspendedAt;
    private String suspendedReason;
    private UUID suspendedBy;
    private String logoUrl;
    private String coverImageUrl;
    private String logoPublicId;
    private String coverImagePublicId;
    private String description;
    private String taxCode;
    private String website;
    private Integer companySize;
    private Integer foundedYear;
    private String contactEmail;
    private String contactPhone;
    private String address;
    private Location location;
    private Industry industry;
    private Instant createdAt;
    private Instant updatedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public VerificationStatus getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(VerificationStatus verificationStatus) { this.verificationStatus = verificationStatus; }

    public CompanyStatus getStatus() { return status; }
    public void setStatus(CompanyStatus status) { this.status = status != null ? status : CompanyStatus.ACTIVE; }

    public Instant getSuspendedAt() { return suspendedAt; }
    public void setSuspendedAt(Instant suspendedAt) { this.suspendedAt = suspendedAt; }

    public String getSuspendedReason() { return suspendedReason; }
    public void setSuspendedReason(String suspendedReason) { this.suspendedReason = suspendedReason; }

    public UUID getSuspendedBy() { return suspendedBy; }
    public void setSuspendedBy(UUID suspendedBy) { this.suspendedBy = suspendedBy; }

    public boolean isSuspended() {
        return status == CompanyStatus.SUSPENDED;
    }

    public void suspend(UUID adminId, String reason, Instant now) {
        this.status = CompanyStatus.SUSPENDED;
        this.suspendedAt = now;
        this.suspendedReason = reason;
        this.suspendedBy = adminId;
    }

    public void restore() {
        this.status = CompanyStatus.ACTIVE;
        this.suspendedAt = null;
        this.suspendedReason = null;
        this.suspendedBy = null;
    }

    public String getLogoUrl() { return logoUrl; }
    public void setLogoUrl(String logoUrl) { this.logoUrl = logoUrl; }

    public String getCoverImageUrl() { return coverImageUrl; }
    public void setCoverImageUrl(String coverImageUrl) { this.coverImageUrl = coverImageUrl; }

    public String getLogoPublicId() { return logoPublicId; }
    public void setLogoPublicId(String logoPublicId) { this.logoPublicId = logoPublicId; }

    public String getCoverImagePublicId() { return coverImagePublicId; }
    public void setCoverImagePublicId(String coverImagePublicId) { this.coverImagePublicId = coverImagePublicId; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getTaxCode() { return taxCode; }
    public void setTaxCode(String taxCode) { this.taxCode = taxCode; }

    public String getWebsite() { return website; }
    public void setWebsite(String website) { this.website = website; }

    public Integer getCompanySize() { return companySize; }
    public void setCompanySize(Integer companySize) { this.companySize = companySize; }

    public Integer getFoundedYear() { return foundedYear; }
    public void setFoundedYear(Integer foundedYear) { this.foundedYear = foundedYear; }

    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }

    public String getContactPhone() { return contactPhone; }
    public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public Location getLocation() { return location; }
    public void setLocation(Location location) { this.location = location; }

    public Industry getIndustry() { return industry; }
    public void setIndustry(Industry industry) { this.industry = industry; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
