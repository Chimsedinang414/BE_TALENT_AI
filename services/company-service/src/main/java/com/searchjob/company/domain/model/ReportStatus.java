package com.searchjob.company.domain.model;

public enum ReportStatus {
    PENDING,        // Đang chờ tiếp nhận
    INVESTIGATING,  // Đang điều tra, xác minh
    RESOLVED,       // Đã xử lý (đã gỡ tin hoặc cảnh cáo/khóa doanh nghiệp)
    DISMISSED       // Bác bỏ (báo cáo không có căn cứ)
}
