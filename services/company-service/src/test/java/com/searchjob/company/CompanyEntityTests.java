package com.searchjob.company;

import com.searchjob.company.adapter.out.persistence.entity.Company;
import com.searchjob.company.adapter.out.persistence.entity.CompanyAsset;
import com.searchjob.company.domain.model.CompanyAssetKind;
import com.searchjob.company.adapter.out.persistence.entity.Industry;
import com.searchjob.company.adapter.out.persistence.entity.Location;
import com.searchjob.company.domain.model.VerificationStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import jakarta.validation.Validator;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class CompanyEntityTests {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private Validator validator;

    @Test
    void persistsNormalizedCompanyAssetMetadata() {
        Company company = company("TAX-ASSET");
        entityManager.persist(company);

        CompanyAsset asset = new CompanyAsset();
        asset.setCompany(company);
        asset.setCompanyName(company.getName());
        asset.setKind(CompanyAssetKind.LOGO);
        asset.setSourceFormat("WEBP");
        asset.setMimeType("image/webp");
        asset.setOriginalFilename("logo.webp");
        asset.setOriginalFilePath("shared/img/logo.webp");
        asset.setNormalizedFilePath("shared/img/normalized/logo.png");
        asset.setSha256("0123456789abcdef".repeat(4));
        asset.setFileSizeBytes(3846);
        asset.setOriginalWidth(170);
        asset.setOriginalHeight(170);
        asset.setNormalizedWidth(256);
        asset.setNormalizedHeight(256);
        entityManager.persist(asset);
        entityManager.flush();

        entityManager.clear();
        CompanyAsset loaded = entityManager.find(CompanyAsset.class, asset.getId());
        assertEquals("logo.webp", loaded.getOriginalFilename());
        assertEquals(256, loaded.getNormalizedWidth());
        assertEquals(256, loaded.getNormalizedHeight());
        assertEquals("0123456789abcdef".repeat(4), loaded.getSha256());
    }

    @Test
    void persistsLongProfileWithLazyReferencesAndStringStatus() {
        Industry industry = new Industry();
        industry.setName("Software");
        entityManager.persist(industry);

        Location location = new Location();
        location.setName("Da Nang");
        entityManager.persist(location);

        Company company = company("TAX-001");
        company.setIndustry(industry);
        company.setLocation(location);
        entityManager.persist(company);
        // Different companies may share a name, website and default logo.
        entityManager.persist(company("TAX-002"));
        entityManager.flush();

        UUID id = company.getId();
        assertNotNull(id);
        assertNotNull(company.getCreatedAt());
        assertNotNull(company.getUpdatedAt());
        assertEquals("UNVERIFIED", entityManager.createNativeQuery(
                "select verification_status from company.companies where id = :id", String.class)
                .setParameter("id", id).getSingleResult());

        entityManager.clear();
        Company loaded = entityManager.find(Company.class, id);
        assertEquals("Company profile. ".repeat(100), loaded.getDescription());
        assertEquals(VerificationStatus.UNVERIFIED, loaded.getVerificationStatus());
        assertFalse(Hibernate.isInitialized(loaded.getIndustry()));
        assertFalse(Hibernate.isInitialized(loaded.getLocation()));
        assertEquals("Software", loaded.getIndustry().getName());
        assertEquals("Da Nang", loaded.getLocation().getName());
    }

    @Test
    void updatesTimestampWhilePreservingCreationTime() {
        Company company = company("TAX-003");
        entityManager.persist(company);
        entityManager.flush();

        Instant original = Instant.parse("2000-01-01T00:00:00Z");
        entityManager.createNativeQuery("""
                update company.companies set created_at = :original, updated_at = :original where id = :id
                """).setParameter("original", original).setParameter("id", company.getId()).executeUpdate();
        entityManager.clear();

        Company loaded = entityManager.find(Company.class, company.getId());
        loaded.setName("Updated company");
        entityManager.flush();
        entityManager.refresh(loaded);

        assertEquals(original, loaded.getCreatedAt());
        assertTrue(loaded.getUpdatedAt().isAfter(original));
    }

    @Test
    void rejectsDuplicateTaxCodes() {
        entityManager.persist(company("TAX-DUPLICATE"));
        entityManager.flush();
        entityManager.persist(company("TAX-DUPLICATE"));
        assertThrows(PersistenceException.class, () -> entityManager.flush());
    }

    @Test
    void rejectsUnknownIndustryReference() {
        Company company = company("TAX-004");
        company.setIndustry(entityManager.getReference(Industry.class, Long.MAX_VALUE));
        entityManager.persist(company);
        assertThrows(PersistenceException.class, () -> entityManager.flush());
    }

    @Test
    void rejectsMultipleProfilesForOneOwner() {
        Company first = company("TAX-OWNER-1");
        Company second = company("TAX-OWNER-2");
        second.setUserId(first.getUserId());
        entityManager.persist(first);
        entityManager.flush();
        entityManager.persist(second);
        assertThrows(PersistenceException.class, () -> entityManager.flush());
    }

    @Test
    void rejectsConcurrentProfileChanges() {
        Company company = company("TAX-CONCURRENT");
        entityManager.persist(company);
        entityManager.flush();
        entityManager.createNativeQuery(
                "update company.companies set version = version + 1 where id = :id")
                .setParameter("id", company.getId()).executeUpdate();
        company.setName("Stale update");
        assertThrows(jakarta.persistence.OptimisticLockException.class, () -> entityManager.flush());
    }

    @Test
    void validatesRequiredFieldsAndEmployeeCount() {
        Company company = company("TAX-005");
        assertTrue(validator.validate(company).isEmpty());
        company.setName(" ");
        company.setUserId(null);
        company.setVerificationStatus(null);
        company.setCompanySize(-1);
        company.setFoundedYear(0);
        company.setContactEmail("invalid-email");

        var invalidFields = validator.validate(company).stream()
                .map(violation -> violation.getPropertyPath().toString()).toList();
        assertTrue(invalidFields.containsAll(java.util.List.of(
                "name", "userId", "verificationStatus", "companySize", "foundedYear", "contactEmail")));
    }

    private Company company(String taxCode) {
        Company company = new Company();
        company.setName("Talent AI");
        company.setUserId(UUID.randomUUID());
        company.setDescription("Company profile. ".repeat(100));
        company.setTaxCode(taxCode);
        company.setLogoUrl("https://example.com/default-logo.png");
        company.setWebsite("https://example.com");
        return company;
    }
}
