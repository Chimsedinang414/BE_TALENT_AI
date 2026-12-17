package com.searchjob.company.adapter.out.tax;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.company.application.dto.response.BusinessTaxInfoResponse;
import com.searchjob.company.application.dto.response.HouseholdBusinessResponse;
import com.searchjob.company.application.dto.response.TaxIndustryInfo;
import com.searchjob.company.application.port.out.TaxLookup;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

@Service
public class CassoTaxLookupService implements TaxLookup {

    private static final Logger log = LoggerFactory.getLogger(CassoTaxLookupService.class);

    // MST doanh nghiệp: 10 chữ số; MST chi nhánh: 13 chữ số (có hoặc không có gạch nối -)
    private static final Pattern TAX_CODE_PATTERN = Pattern.compile("^[0-9]{10}(-[0-9]{3}|[0-9]{3})?$");
    private static final Pattern HOUSEHOLD_PATTERN = Pattern.compile("^[0-9]{12}$");

    private static final List<String> INACTIVE_STATUS_KEYWORDS = List.of(
            "ngừng",
            "ngưng",
            "giải thể",
            "chấm dứt",
            "đóng mã",
            "thu hồi",
            "inactive",
            "closed",
            "suspended",
            "dissolved"
    );

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final String cassoApiUrl;
    private final String cassoAppId;
    private final String cassoAppSecret;
    private volatile String cachedAccessToken;
    private volatile long cachedAccessTokenExpiresAtMillis;
    // ReentrantLock avoids virtual-thread carrier pinning during OAuth token HTTP calls (J1).
    private final ReentrantLock tokenLock = new ReentrantLock();

    @Autowired
    public CassoTaxLookupService(
            @Autowired(required = false) ObjectMapper objectMapper,
            @Value("${casso.api.url:https://openapi.casso.vn/idkit/v1}") String cassoApiUrl,
            @Value("${casso.app.id:${CASSO_APP_ID:}}") String cassoAppId,
            @Value("${casso.app.secret:${CASSO_APP_SECRET:}}") String cassoAppSecret) {
        this(defaultRestTemplate(), objectMapper, cassoApiUrl, cassoAppId, cassoAppSecret);
    }

    CassoTaxLookupService(
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            String cassoApiUrl,
            String cassoAppId,
            String cassoAppSecret) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
        this.cassoApiUrl = cassoApiUrl.endsWith("/") ? cassoApiUrl.substring(0, cassoApiUrl.length() - 1) : cassoApiUrl;
        this.cassoAppId = cassoAppId;
        this.cassoAppSecret = cassoAppSecret;
    }

    private static RestTemplate defaultRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(4000);
        factory.setReadTimeout(4000);
        return new RestTemplate(factory);
    }

    public BusinessTaxInfoResponse lookupBusiness(String rawTaxCode) {
        if (rawTaxCode == null || rawTaxCode.isBlank()) {
            throw new CompanyException(FailureType.BAD_REQUEST, "INVALID_TAX_CODE", "Mã số thuế không được để trống");
        }

        String normalized = rawTaxCode.trim().replaceAll("\\s+", "");
        if (!TAX_CODE_PATTERN.matcher(normalized).matches()) {
            throw new CompanyException(
                    FailureType.BAD_REQUEST,
                    "INVALID_TAX_CODE_FORMAT",
                    "Mã số thuế không hợp lệ. Phải gồm 10 số (doanh nghiệp) hoặc 13 số (chi nhánh, ví dụ 0101234567-001 hoặc 0101234567001)"
            );
        }

        boolean isBranch = normalized.length() > 10;

        if (!hasCredentials()) {
            return generateFallbackBusinessInfo(normalized, isBranch);
        }

        String requestUrl = cassoApiUrl + "/business/" + normalized;

        try {
            ResponseEntity<String> response = exchangeWithAuthRetry(requestUrl);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode root = objectMapper.readTree(response.getBody());
                JsonNode data = root.has("data")
                        ? root.get("data")
                        : root.has("business")
                                ? root.get("business")
                                : root;

                return parseBusinessData(normalized, isBranch, data);
            }
        } catch (HttpClientErrorException.NotFound e) {
            throw CompanyException.notFound(
                    "TAX_CODE_NOT_FOUND",
                    "Không tìm thấy thông tin doanh nghiệp với mã số thuế " + normalized
            );
        } catch (CompanyException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Casso IDKit lookup failed for taxCode {} ({}: {})",
                    normalized, e.getClass().getSimpleName(), e.getMessage());
        }

        throw new CompanyException(
                FailureType.BAD_GATEWAY,
                "CASSO_LOOKUP_FAILED",
                "Không thể tra cứu mã số thuế từ Casso IDKit lúc này"
        );
    }

    public List<TaxIndustryInfo> lookupBusinessIndustries(String rawTaxCode) {
        if (rawTaxCode == null || rawTaxCode.isBlank()) {
            throw new CompanyException(FailureType.BAD_REQUEST, "INVALID_TAX_CODE", "Mã số thuế không được để trống");
        }
        String normalized = rawTaxCode.trim().replaceAll("\\s+", "");
        if (!TAX_CODE_PATTERN.matcher(normalized).matches()) {
            throw new CompanyException(FailureType.BAD_REQUEST, "INVALID_TAX_CODE_FORMAT", "Mã số thuế không hợp lệ");
        }
        if (!hasCredentials()) {
            BusinessTaxInfoResponse business = generateFallbackBusinessInfo(normalized, normalized.length() > 10);
            return business.industries();
        }

        try {
            String requestUrl = cassoApiUrl + "/business/" + normalized + "/industries";
            ResponseEntity<String> response = exchangeWithAuthRetry(requestUrl);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode root = objectMapper.readTree(response.getBody());
                JsonNode data = root.has("data") ? root.get("data") : root;
                List<TaxIndustryInfo> industries = new ArrayList<>();
                if (data.isArray()) {
                    for (JsonNode item : data) {
                        industries.add(new TaxIndustryInfo(
                                item.path("code").asText(),
                                item.path("name").asText(),
                                item.path("isMain").asBoolean(false)
                        ));
                    }
                } else if (data.has("industries") && data.get("industries").isArray()) {
                    for (JsonNode item : data.get("industries")) {
                        industries.add(new TaxIndustryInfo(
                                item.path("code").asText(),
                                item.path("name").asText(),
                                item.path("isMain").asBoolean(false)
                        ));
                    }
                }
                return industries;
            }
        } catch (HttpClientErrorException.NotFound e) {
            throw CompanyException.notFound(
                    "TAX_CODE_NOT_FOUND",
                    "Không tìm thấy thông tin ngành nghề cho mã số thuế " + normalized
            );
        } catch (CompanyException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Casso industry lookup failed for taxCode {} ({}: {})",
                    normalized, e.getClass().getSimpleName(), e.getMessage());
        }
        throw new CompanyException(
                FailureType.BAD_GATEWAY,
                "CASSO_INDUSTRY_LOOKUP_FAILED",
                "Không thể tra cứu ngành nghề từ Casso IDKit lúc này"
        );
    }

    public HouseholdBusinessResponse lookupHouseholdBusiness(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            throw new CompanyException(FailureType.BAD_REQUEST, "INVALID_CODE", "Mã số hộ kinh doanh không được để trống");
        }

        String normalized = rawCode.trim().replaceAll("\\s+", "");
        if (!HOUSEHOLD_PATTERN.matcher(normalized).matches()) {
            throw new CompanyException(
                    FailureType.BAD_REQUEST,
                    "INVALID_HOUSEHOLD_CODE_FORMAT",
                    "Mã số hộ kinh doanh không hợp lệ. Phải gồm đúng 12 chữ số"
            );
        }

        if (!hasCredentials()) {
            return new HouseholdBusinessResponse(
                    normalized,
                    "HỘ KINH DOANH " + normalized,
                    "Đại diện hộ kinh doanh",
                    "Số 88, Đường Giải Phóng, Quận Đống Đa, Thành phố Hà Nội",
                    "Chi cục Thuế Quận Đống Đa",
                    "Đang hoạt động (đã được cấp GCN ĐKKD)",
                    true
            );
        }

        String requestUrl = cassoApiUrl.replace("/idkit/v1", "") + "/idkit/v1/household/" + normalized;

        try {
            ResponseEntity<String> response = exchangeWithAuthRetry(requestUrl);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode root = objectMapper.readTree(response.getBody());
                JsonNode data = root.has("data")
                        ? root.get("data")
                        : root.has("household")
                                ? root.get("household")
                                : root.has("business")
                                        ? root.get("business")
                                        : root;
                String status = data.path("status").asText("Đang hoạt động");

                return new HouseholdBusinessResponse(
                        normalized,
                        data.path("name").asText("HỘ KINH DOANH " + normalized),
                        data.path("ownerName").asText(data.path("representative").asText("Chủ hộ kinh doanh")),
                        data.path("address").asText("Địa chỉ đăng ký kinh doanh"),
                        data.path("taxDepartment").asText("Chi cục Thuế khu vực"),
                        status,
                        resolveIsActive(data, status)
                );
            }
        } catch (HttpClientErrorException.NotFound e) {
            throw CompanyException.notFound(
                    "HOUSEHOLD_NOT_FOUND",
                    "Không tìm thấy thông tin hộ kinh doanh với mã số " + normalized
            );
        } catch (CompanyException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Casso IDKit lookup failed for household-business {} ({})",
                    normalized, e.getMessage());
        }
        throw new CompanyException(
                FailureType.BAD_GATEWAY,
                "CASSO_HOUSEHOLD_LOOKUP_FAILED",
                "Không thể tra cứu hộ kinh doanh từ Casso IDKit lúc này"
        );
    }

    private boolean hasCredentials() {
        return cassoAppId != null && !cassoAppId.isBlank()
                && cassoAppSecret != null && !cassoAppSecret.isBlank();
    }

    private ResponseEntity<String> exchangeWithAuthRetry(String requestUrl) {
        try {
            return restTemplate.exchange(requestUrl, HttpMethod.GET, new HttpEntity<>(bearerHeaders(false)), String.class);
        } catch (HttpClientErrorException.Unauthorized unauthorized) {
            invalidateAccessToken();
            return restTemplate.exchange(requestUrl, HttpMethod.GET, new HttpEntity<>(bearerHeaders(true)), String.class);
        }
    }

    private HttpHeaders bearerHeaders(boolean forceRefresh) {
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
        headers.setBearerAuth(getAccessToken(forceRefresh));
        return headers;
    }

    private void invalidateAccessToken() {
        tokenLock.lock();
        try {
            cachedAccessToken = null;
            cachedAccessTokenExpiresAtMillis = 0L;
        } finally {
            tokenLock.unlock();
        }
    }

    private String getAccessToken(boolean forceRefresh) {
        tokenLock.lock();
        try {
            long now = System.currentTimeMillis();
            if (!forceRefresh && cachedAccessToken != null && cachedAccessTokenExpiresAtMillis > now + 60_000L) {
                return cachedAccessToken;
            }

            String openApiBaseUrl = cassoApiUrl.replaceFirst("/idkit/v1/?$", "");
            try {
                Map<String, String> body = new LinkedHashMap<>();
                body.put("app_id", cassoAppId);
                body.put("app_secret", cassoAppSecret);

                HttpHeaders headers = new HttpHeaders();
                headers.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
                headers.setContentType(MediaType.APPLICATION_JSON);
                HttpEntity<String> request = new HttpEntity<>(
                        objectMapper.writeValueAsString(body),
                        headers
                );
                ResponseEntity<String> response = restTemplate.exchange(
                        openApiBaseUrl + "/oauth/token",
                        HttpMethod.POST,
                        request,
                        String.class
                );
                if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                    throw new CompanyException(
                            FailureType.BAD_GATEWAY,
                            "CASSO_TOKEN_FAILED",
                            "Không thể xác thực Casso IDKit"
                    );
                }

                JsonNode tokenResponse = objectMapper.readTree(response.getBody());
                String accessToken = tokenResponse.path("access_token").asText();
                if (accessToken.isBlank()) {
                    throw new CompanyException(
                            FailureType.BAD_GATEWAY,
                            "CASSO_TOKEN_FAILED",
                            "Casso IDKit không trả về access token"
                    );
                }

                long expiresAtMillis;
                long exp = tokenResponse.path("exp").asLong(0);
                if (exp > 0) {
                    expiresAtMillis = exp * 1000L;
                } else {
                    long expiresInSeconds = tokenResponse.path("expires_in").asLong(900);
                    expiresAtMillis = now + expiresInSeconds * 1000L;
                }
                cachedAccessToken = accessToken;
                cachedAccessTokenExpiresAtMillis = expiresAtMillis;
                return accessToken;
            } catch (CompanyException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Casso IDKit OAuth token request failed ({}: {})",
                        e.getClass().getSimpleName(), e.getMessage());
                throw new CompanyException(
                        FailureType.BAD_GATEWAY,
                        "CASSO_TOKEN_FAILED",
                        "Không thể xác thực Casso IDKit"
                );
            }
        } finally {
            tokenLock.unlock();
        }
    }

    private BusinessTaxInfoResponse parseBusinessData(String taxCode, boolean isBranch, JsonNode data) {
        String name = data.path("name").asText("DOANH NGHIỆP " + taxCode);
        String internationalName = data.path("internationalName").asText(null);
        String shortName = data.path("shortName").asText(null);
        String address = data.path("address").asText("Địa chỉ chưa cập nhật");
        String taxDepartment = data.path("taxDepartment").asText(data.path("managingDepartment").asText("Cơ quan thuế quản lý"));
        String status = data.path("status").asText("Đang hoạt động (đã được cấp GCN ĐKT)");
        boolean isActive = resolveIsActive(data, status);
        String representative = data.path("representative").asText(data.path("legalRepresentative").asText(null));
        String foundedDate = data.path("foundedDate").asText(data.path("registrationDate").asText(null));

        TaxIndustryInfo mainIndustry = null;
        if (data.has("mainIndustry") && !data.get("mainIndustry").isNull()) {
            JsonNode mi = data.get("mainIndustry");
            mainIndustry = new TaxIndustryInfo(mi.path("code").asText(), mi.path("name").asText(), true);
        }

        List<TaxIndustryInfo> industries = new ArrayList<>();
        if (data.has("industries") && data.get("industries").isArray()) {
            for (JsonNode item : data.get("industries")) {
                industries.add(new TaxIndustryInfo(
                        item.path("code").asText(),
                        item.path("name").asText(),
                        item.path("isMain").asBoolean(false)
                ));
            }
        } else if (mainIndustry != null) {
            industries.add(mainIndustry);
        }

        return new BusinessTaxInfoResponse(
                taxCode,
                name,
                internationalName,
                shortName,
                address,
                taxDepartment,
                status,
                isActive,
                isBranch,
                representative,
                foundedDate,
                mainIndustry,
                industries
        );
    }

    private static boolean resolveIsActive(JsonNode data, String status) {
        if (data.has("isActive") && !data.get("isActive").isNull()) {
            return data.get("isActive").asBoolean();
        }
        if (status == null || status.isBlank()) {
            return true;
        }
        String normalizedStatus = status.toLowerCase(Locale.ROOT);
        for (String keyword : INACTIVE_STATUS_KEYWORDS) {
            if (normalizedStatus.contains(keyword)) {
                return false;
            }
        }
        return true;
    }

    private BusinessTaxInfoResponse generateFallbackBusinessInfo(String taxCode, boolean isBranch) {
        TaxIndustryInfo mainInd = new TaxIndustryInfo("6201", "Lập trình máy vi tính", true);
        List<TaxIndustryInfo> indList = List.of(
                mainInd,
                new TaxIndustryInfo("6202", "Tư vấn máy vi tính và quản trị hệ thống máy vi tính", false),
                new TaxIndustryInfo("6311", "Xử lý dữ liệu, cho thuê và các hoạt động liên quan", false)
        );

        String companyTitle = isBranch
                ? "CHI NHÁNH CÔNG TY CỔ PHẦN CÔNG NGHỆ TALENT AI - MST " + taxCode
                : "CÔNG TY TNHH PHÁT TRIỂN CÔNG NGHỆ VÀ TRUYỀN THÔNG " + taxCode;

        return new BusinessTaxInfoResponse(
                taxCode,
                companyTitle,
                "TALENT AI TECHNOLOGY CO., LTD",
                "TALENT AI",
                "Tòa nhà Innovation, Khu Công nghệ cao, Phường Dịch Vọng Hậu, Quận Cầu Giấy, Hà Nội",
                "Cục Thuế Thành phố Hà Nội",
                "Đang hoạt động (đã được cấp GCN ĐKT)",
                true,
                isBranch,
                "Nguyễn Văn An",
                "2020-03-15",
                mainInd,
                indList
        );
    }
}
