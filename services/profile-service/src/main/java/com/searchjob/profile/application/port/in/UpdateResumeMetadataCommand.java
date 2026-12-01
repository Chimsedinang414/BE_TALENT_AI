package com.searchjob.profile.application.port.in;

/** Input command for updating resume title or default status. */
public record UpdateResumeMetadataCommand(
        String title,
        Boolean isDefault
) {}
