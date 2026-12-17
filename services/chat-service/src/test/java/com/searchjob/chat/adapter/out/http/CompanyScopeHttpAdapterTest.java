package com.searchjob.chat.adapter.out.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.security.ChatPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class CompanyScopeHttpAdapterTest {
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final CompanyScopeHttpAdapter adapter = new CompanyScopeHttpAdapter(
            builder, new ObjectMapper(), request, "http://company");

    private void authenticate(String role) {
        var principal = new ChatPrincipal("user", Set.of(role));
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(principal, null, role));
        request.addHeader("Authorization", "Bearer test");
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        server.verify();
    }

    @Test
    void verifiesCompanyWithTheCallerToken() {
        authenticate("ROLE_RECRUITER");
        server.expect(requestTo("http://company/api/v1/recruiter/company"))
                .andExpect(header("Authorization", "Bearer test"))
                .andRespond(withSuccess("{\"data\":{\"id\":\"company-A\"}}", MediaType.APPLICATION_JSON));
        assertThat(adapter.companyFor("user")).isEqualTo("company-A");
    }

    @Test
    void candidateCanOnlyUseOwnInbox() {
        authenticate("ROLE_CANDIDATE");
        assertThat(adapter.companyFor("user")).isNull();
        assertThatThrownBy(() -> adapter.companyFor("other")).isInstanceOf(ChatDomainException.class);
    }

    @Test
    void companyFailureNeverFallsBackToAnUnverifiedRecruiterId() {
        authenticate("ROLE_RECRUITER");
        server.expect(requestTo("http://company/api/v1/recruiter/company")).andRespond(withServerError());
        assertThatThrownBy(() -> adapter.companyFor("user"))
                .isInstanceOfSatisfying(ChatDomainException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ChatErrorCode.UPSTREAM_UNAVAILABLE));
    }
}
