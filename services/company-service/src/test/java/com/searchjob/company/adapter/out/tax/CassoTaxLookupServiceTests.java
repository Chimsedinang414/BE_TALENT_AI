package com.searchjob.company.adapter.out.tax;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.application.dto.response.BusinessTaxInfoResponse;
import com.searchjob.company.application.dto.response.HouseholdBusinessResponse;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

class CassoTaxLookupServiceTests {

    private static final String BASE_URL = "https://openapi.casso.vn/idkit/v1";
    private static final String TOKEN_URL = "https://openapi.casso.vn/oauth/token";

    private MockRestServiceServer server;
    private CassoTaxLookupService service;

    @BeforeEach
    void setUp() {
        RestTemplate restTemplate = new RestTemplate();
        server = MockRestServiceServer.createServer(restTemplate);
        service = new CassoTaxLookupService(
                restTemplate,
                new ObjectMapper().findAndRegisterModules(),
                BASE_URL,
                "test-app-id",
                "test-app-secret"
        );
    }

    @Test
    void should_authenticate_cache_token_and_infer_active_status_from_business_response() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"app_id\":\"test-app-id\",\"app_secret\":\"test-app-secret\"}"))
                .andRespond(withSuccess("{\"access_token\":\"token-1\",\"expires_in\":900}", MediaType.APPLICATION_JSON));

        server.expect(requestTo(BASE_URL + "/business/0316794479"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token-1"))
                .andRespond(withSuccess("""
                        {
                          "requestId": "req-1",
                          "business": {
                            "taxCode": "0316794479",
                            "name": "CÔNG TY TNHH CASSO",
                            "address": "TP. Hồ Chí Minh",
                            "taxDepartment": "Thuế cơ sở 2 Thành phố Hồ Chí Minh",
                            "status": "NNT đang hoạt động"
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        server.expect(requestTo(BASE_URL + "/business/0109998888"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token-1"))
                .andRespond(withSuccess("""
                        {
                          "requestId": "req-2",
                          "business": {
                            "taxCode": "0109998888",
                            "name": "CÔNG TY ĐÃ NGỪNG HOẠT ĐỘNG",
                            "address": "Hà Nội",
                            "taxDepartment": "Cục Thuế TP Hà Nội",
                            "status": "NNT ngừng hoạt động nhưng chưa hoàn thành thủ tục đóng MST"
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        BusinessTaxInfoResponse active = service.lookupBusiness("0316794479");
        assertThat(active.name()).isEqualTo("CÔNG TY TNHH CASSO");
        assertThat(active.taxDepartment()).isEqualTo("Thuế cơ sở 2 Thành phố Hồ Chí Minh");
        assertThat(active.isActive()).isTrue();

        BusinessTaxInfoResponse inactive = service.lookupBusiness("0109998888");
        assertThat(inactive.name()).isEqualTo("CÔNG TY ĐÃ NGỪNG HOẠT ĐỘNG");
        assertThat(inactive.isActive()).isFalse();

        server.verify();
    }

    @Test
    void should_refresh_token_and_retry_once_on_unauthorized() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"stale-token\",\"expires_in\":900}", MediaType.APPLICATION_JSON));

        server.expect(requestTo(BASE_URL + "/business/0316794479"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer stale-token"))
                .andRespond(withUnauthorizedRequest());

        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"fresh-token\",\"expires_in\":900}", MediaType.APPLICATION_JSON));

        server.expect(requestTo(BASE_URL + "/business/0316794479"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer fresh-token"))
                .andRespond(withSuccess("""
                        {
                          "business": {
                            "taxCode": "0316794479",
                            "name": "CÔNG TY TNHH CASSO",
                            "address": "TP. Hồ Chí Minh",
                            "taxDepartment": "Cục Thuế TP.HCM",
                            "status": "NNT đang hoạt động"
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        BusinessTaxInfoResponse result = service.lookupBusiness("0316794479");

        assertThat(result.name()).isEqualTo("CÔNG TY TNHH CASSO");
        assertThat(result.isActive()).isTrue();
        server.verify();
    }

    @Test
    void should_throw_not_found_when_casso_returns_404() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"token-1\",\"expires_in\":900}", MediaType.APPLICATION_JSON));

        server.expect(requestTo(BASE_URL + "/business/0100000000"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> service.lookupBusiness("0100000000"))
                .isInstanceOf(CompanyException.class)
                .satisfies(ex -> {
                    CompanyException ce = (CompanyException) ex;
                    assertThat(ce.getStatus()).isEqualTo(FailureType.NOT_FOUND);
                    assertThat(ce.getCode()).isEqualTo("TAX_CODE_NOT_FOUND");
                });
        server.verify();
    }

    @Test
    void should_parse_household_wrapper_and_infer_inactive_status() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"token-1\",\"expires_in\":900}", MediaType.APPLICATION_JSON));

        server.expect(requestTo(BASE_URL + "/household/080066008592"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token-1"))
                .andRespond(withSuccess("""
                        {
                          "household": {
                            "name": "HỘ KINH DOANH MINH ANH",
                            "representative": "Trần Minh Anh",
                            "address": "Quận 1, TP.HCM",
                            "taxDepartment": "Chi cục Thuế Quận 1",
                            "status": "NNT tạm ngừng kinh doanh"
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        HouseholdBusinessResponse result = service.lookupHouseholdBusiness("080066008592");

        assertThat(result.name()).isEqualTo("HỘ KINH DOANH MINH ANH");
        assertThat(result.ownerName()).isEqualTo("Trần Minh Anh");
        assertThat(result.isActive()).isFalse();
        server.verify();
    }
}
