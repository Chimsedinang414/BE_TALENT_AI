package com.searchjob.notification.entity;

public enum NotificationType {
    // ---- A. Dành cho Ứng viên (Candidate) ----
    APPLICATION_SUBMITTED("application_submitted", "Nộp hồ sơ thành công"),
    APPLICATION_STATUS_CHANGED("application_status_changed", "Cập nhật trạng thái hồ sơ"),
    INTERVIEW_INVITED("interview_invited", "Lời mời phỏng vấn"),
    INTERVIEW_UPDATED("interview_updated", "Dời lịch phỏng vấn"),
    INTERVIEW_CANCELLED("interview_cancelled", "Hủy lịch phỏng vấn"),
    INTERVIEW_RESULT("interview_result", "Kết quả phỏng vấn"),
    JOB_RECOMMENDED("job_recommended", "Gợi ý việc làm phù hợp"),

    // ---- B. Dành cho Nhà tuyển dụng (Recruiter / Company) ----
    RECRUITER_NEW_APPLICATION("recruiter_new_application", "Có ứng viên ứng tuyển mới"),
    APPLICATION_WITHDRAWN("application_withdrawn", "Ứng viên rút hồ sơ"),
    INTERVIEW_RESPONSE("interview_response", "Phản hồi lời mời phỏng vấn"),
    COMPANY_VERIFICATION("company_verification", "Kết quả xác thực doanh nghiệp"),
    JOB_MODERATED("job_moderated", "Duyệt tin tuyển dụng"),
    PAYMENT_COMPLETED("payment_completed", "Thanh toán thành công"),
    PAYMENT_FAILED("payment_failed", "Thanh toán thất bại"),
    SUBSCRIPTION_ACTIVATED("subscription_activated", "Kích hoạt gói dịch vụ thành công"),
    SUBSCRIPTION_EXPIRING("subscription_expiring", "Gói dịch vụ sắp hết hạn"),
    SUBSCRIPTION_EXPIRED("subscription_expired", "Gói dịch vụ đã hết hạn"),

    // ---- C. Thông báo Chung & Bảo mật ----
    AUTH_OTP_REQUESTED("auth_otp_requested", "Mã OTP xác thực / Quên mật khẩu"),
    PASSWORD_CHANGED("password_changed", "Mật khẩu đã thay đổi"),
    ACCOUNT_LOCKED("account_locked", "Tài khoản bị khóa"),
    REPORT_UPDATE("report_update", "Cập nhật xử lý báo cáo"),
    CHAT_MESSAGE("chat_message", "Tin nhắn mới"),
    SYSTEM("system", "Thông báo hệ thống");

    private final String code;
    private final String defaultTitle;

    NotificationType(String code, String defaultTitle) {
        this.code = code;
        this.defaultTitle = defaultTitle;
    }

    public String getCode() {
        return code;
    }

    public String getDefaultTitle() {
        return defaultTitle;
    }

    public static NotificationType fromCode(String code) {
        if (code == null) return SYSTEM;
        for (NotificationType type : values()) {
            if (type.code.equalsIgnoreCase(code) || type.name().equalsIgnoreCase(code)) {
                return type;
            }
        }
        return SYSTEM;
    }
}

