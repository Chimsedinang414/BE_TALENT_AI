package com.searchjob.profile.domain.model.cv;

import java.util.Arrays;
import java.util.Objects;

/**
 * Binary media bytes and MIME type streamed back for private CV asset downloads.
 */
public record CvMediaData(
        byte[] content,
        String mimeType
) {
    public CvMediaData {
        content = content == null ? new byte[0] : content.clone();
    }

    @Override
    public byte[] content() {
        return content.clone();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CvMediaData that)) return false;
        return Arrays.equals(content, that.content) && Objects.equals(mimeType, that.mimeType);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(mimeType);
        result = 31 * result + Arrays.hashCode(content);
        return result;
    }

    @Override
    public String toString() {
        return "CvMediaData[contentLength=" + content.length + ", mimeType=" + mimeType + "]";
    }
}
