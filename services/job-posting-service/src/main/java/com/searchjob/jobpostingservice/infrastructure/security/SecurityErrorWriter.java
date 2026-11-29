package com.searchjob.jobpostingservice.infrastructure.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;

public final class SecurityErrorWriter {
    private SecurityErrorWriter() {}

    public static void write(HttpServletResponse response, int status, String code, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        // All text arguments are fixed server-side strings.
        response.getWriter().write("""
                {"error":{"code":"%s","message":"%s","timestamp":"%s","fieldErrors":[]}}
                """.formatted(code, message, Instant.now()));
    }
}

