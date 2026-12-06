package com.searchjob.profile.domain.exception;

/**
 * Raised when an uploaded CV image asset is empty, oversized, unsupported, corrupt, or unowned.
 */
public class CvAssetInvalidException extends ProfileDomainException {

    public static final String ERROR_CODE = "CV_ASSET_INVALID";

    public CvAssetInvalidException(String message) {
        super(ERROR_CODE, message);
    }

    public CvAssetInvalidException(String message, Throwable cause) {
        super(ERROR_CODE, message, cause);
    }
}
