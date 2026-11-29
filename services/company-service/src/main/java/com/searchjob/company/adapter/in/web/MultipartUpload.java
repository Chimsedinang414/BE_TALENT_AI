package com.searchjob.company.adapter.in.web;

import com.searchjob.company.application.model.UploadFile;
import java.io.IOException;
import org.springframework.web.multipart.MultipartFile;

public record MultipartUpload(MultipartFile file) implements UploadFile {
    public static UploadFile from(MultipartFile file) { return file == null ? null : new MultipartUpload(file); }
    public boolean isEmpty() { return file.isEmpty(); }
    public long getSize() { return file.getSize(); }
    public String getContentType() { return file.getContentType(); }
    public String getOriginalFilename() { return file.getOriginalFilename(); }
    public byte[] getBytes() throws IOException { return file.getBytes(); }
}
