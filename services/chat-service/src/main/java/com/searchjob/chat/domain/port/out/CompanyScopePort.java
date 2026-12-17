package com.searchjob.chat.domain.port.out;

/** Null means candidate scope. Fail closed if recruiter membership cannot be verified. */
public interface CompanyScopePort {
    String companyFor(String userId);
}
