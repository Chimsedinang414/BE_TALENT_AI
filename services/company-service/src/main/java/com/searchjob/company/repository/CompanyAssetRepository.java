package com.searchjob.company.repository;

import com.searchjob.company.entity.CompanyAsset;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CompanyAssetRepository extends JpaRepository<CompanyAsset, UUID> {
    Optional<CompanyAsset> findBySha256(String sha256);
}
