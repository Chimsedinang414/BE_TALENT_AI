package com.searchjob.application.exception;

public class ApplicationException extends RuntimeException {
    private final int status;
    private final String code;
    public ApplicationException(int status, String code, String message) { super(message); this.status = status; this.code = code; }
    public int status() { return status; }
    public String code() { return code; }
    public static ApplicationException unavailable(String dependency) {
        return new ApplicationException(503, "DEPENDENCY_UNAVAILABLE", dependency + " is unavailable");
    }
    public static ApplicationException notFound() { return new ApplicationException(404, "APPLICATION_NOT_FOUND", "Application not found"); }
}
