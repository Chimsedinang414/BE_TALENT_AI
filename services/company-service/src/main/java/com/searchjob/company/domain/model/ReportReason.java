package com.searchjob.company.domain.model;

public enum ReportReason {
    HATE_SPEECH,             // Ngôn từ thù địch, kích động phân biệt đối xử
    FRAUD,                  // Dấu hiệu lừa đảo, chiếm đoạt tài sản
    SPAM,                   // Tin rác, quảng cáo không đúng mục đích
    FAKE_INFO,              // Thông tin doanh nghiệp hoặc mô tả công việc giả mạo
    SALARY_SCAM,            // Mức lương mập mờ, bẫy thu phí ứng viên
    INAPPROPRIATE_CONTENT,  // Nội dung không phù hợp, phản cảm, vi phạm thuần phong mỹ tục
    OTHER                   // Lý do khác
}
