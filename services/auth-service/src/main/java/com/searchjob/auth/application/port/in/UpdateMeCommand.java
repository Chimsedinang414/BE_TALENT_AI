package com.searchjob.auth.application.port.in;

/** Input command for updating basic contact details of the authenticated user. */
public record UpdateMeCommand(
        String fullName,
        String phone,
        String address
) {}
