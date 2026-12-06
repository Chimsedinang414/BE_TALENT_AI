package com.searchjob.profile.application.port.out;

import com.searchjob.profile.domain.model.cv.CvAsset;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Outbound persistence port for private CV image asset metadata.
 */
public interface CvAssetPersistencePort {

    CvAsset save(CvAsset asset);

    Optional<CvAsset> findByOwnerIdAndId(String ownerId, String id);

    List<CvAsset> findAllByOwnerIdAndIdIn(String ownerId, Collection<String> ids);
}
