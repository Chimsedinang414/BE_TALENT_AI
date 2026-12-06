package com.searchjob.profile.application.port.out;

import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.cv.CvMediaData;
import com.searchjob.profile.domain.model.cv.CvStoredAssetUpload;

/**
 * Outbound object storage port for uploading original CV images and streaming private media bytes.
 */
public interface CvAssetStoragePort {

    CvStoredAssetUpload uploadOriginalImage(FilePayload file, String ownerId, String assetId);

    CvMediaData downloadBytes(String storageKey, String resourceType);
}
