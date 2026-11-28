package com.searchjob.auth.application.port.out;

/** Outbound port abstracting password hashing and verification (e.g. BCrypt). */
public interface PasswordHasherPort {

    String encode(String rawPassword);

    boolean matches(String rawPassword, String encodedPassword);
}
