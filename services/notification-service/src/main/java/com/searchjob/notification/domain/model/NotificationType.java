package com.searchjob.notification.domain.model;

public enum NotificationType {
    APPLICATION_SUBMITTED("application_submitted", "Nộp hồ sơ ứng tuyển"),
    APPLICATION_STATUS_CHANGED("application_status_changed", "Cập nhật trạng thái hồ sơ"),
    RECRUITER_NEW_APPLICATION("recruiter_new_application", "Ứng viên mới nộp hồ sơ"),
    APPLICATION_WITHDRAWN("application_withdrawn", "Ứng viên rút hồ sơ"),
    INTERVIEW_INVITED("interview_invited", "Mời phỏng vấn"),
    INTERVIEW_UPDATED("interview_updated", "Thay đổi lịch phỏng vấn"),
    INTERVIEW_CANCELLED("interview_cancelled", "Hủy lịch phỏng vấn"),
    INTERVIEW_RESPONSE("interview_response", "Phản hồi lời mời phỏng vấn"),
    INTERVIEW_RESULT("interview_result", "Kết quả phỏng vấn"),
    JOB_RECOMMENDED("job_recommended", "Gợi ý việc làm phù hợp"),
    JOB_MODERATED("job_moderated", "Kết quả duyệt tin tuyển dụng"),
    PAYMENT_COMPLETED("payment_completed", "Thanh toán thành công"),
    PAYMENT_FAILED("payment_failed", "Thanh toán thất bại"),
    SUBSCRIPTION_ACTIVATED("subscription_activated", "Kích hoạt gói dịch vụ thành công"),
    SUBSCRIPTION_EXPIRING("subscription_expiring", "Gói dịch vụ sắp hết hạn"),
    SUBSCRIPTION_EXPIRED("subscription_expired", "Gói dịch vụ đã hết hạn"),
    AUTH_OTP_REQUESTED("auth_otp_requested", "Mã xác thực OTP"),
    PASSWORD_CHANGED("password_changed", "Mật khẩu đã thay đổi"),
    ACCOUNT_LOCKED("account_locked", "Tài khoản bị khóa"),
    COMPANY_VERIFICATION("company_verification", "Xác minh doanh nghiệp"),
    REPORT_UPDATE("report_update", "Cập nhật xử lý báo cáo"),
    CHAT_MESSAGE("chat_message", "Tin nhắn mới"),
    SYSTEM("system", "Thông báo hệ thống");

    private final String code;
    private final String description;

    NotificationType(String code, String description) {
        this.code = code;
        this.description = description;
    }

    public String getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }

    public static NotificationType fromCode(String code) {
        for (NotificationType t : values()) {
            if (t.code.equalsIgnoreCase(code)) {
                return t;
            }
        }
        return SYSTEM;
    }
}
