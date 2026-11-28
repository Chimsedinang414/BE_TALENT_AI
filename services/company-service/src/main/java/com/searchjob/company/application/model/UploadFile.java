package com.searchjob.company.application.model;

import java.io.IOException;

public interface UploadFile {
    boolean isEmpty();
    long getSize();
    String getContentType();
    String getOriginalFilename();
    byte[] getBytes() throws IOException;
}
