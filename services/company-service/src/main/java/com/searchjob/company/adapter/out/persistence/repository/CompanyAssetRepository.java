package com.searchjob.company.adapter.out.persistence.repository;

import com.searchjob.company.adapter.out.persistence.entity.CompanyAsset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompanyAssetRepository extends JpaRepository<CompanyAsset, UUID> {
    Optional<CompanyAsset> findBySha256(String sha256);
}
