package com.searchjob.payment.adapter.out.gateway.casso;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.searchjob.payment.adapter.out.gateway.PaymentSignatureUtils;
import com.searchjob.payment.adapter.out.gateway.vietqr.VietQrAdapter;
import com.searchjob.payment.config.CassoProperties;
import com.searchjob.payment.config.VietQrProperties;
import com.searchjob.payment.domain.exception.InvalidSignatureException;
import com.searchjob.payment.domain.exception.PaymentGatewayException;
import com.searchjob.payment.domain.model.PaymentWebhookNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CassoAdapterTest {

    private static final String WEBHOOK_SECRET = "casso-test-signing-key";

    private ObjectMapper objectMapper;
    private CassoProperties properties;
    private VietQrProperties vietQrProperties;
    private CassoAdapter adapter;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        properties = new CassoProperties();
        properties.setWebhookSecret(WEBHOOK_SECRET);

        vietQrProperties = new VietQrProperties();
        vietQrProperties.setWebhookSecret("legacy-vietqr-secret");
        adapter = new CassoAdapter(
                properties, new VietQrAdapter(vietQrProperties, objectMapper), vietQrProperties, objectMapper);
    }

    @Test
    @DisplayName("verifies Casso V2 signature and parses a VietQR transfer")
    void should_verify_and_parse_casso_transfer() throws Exception {
        long timestamp = System.currentTimeMillis();
        String payload = """
                {
                    "data": {
                        "reference": "BANK-REF-001",
                        "description": "TALENTAI DH1729482103948 thanh toan",
                        "id": 12345,
                        "amount": 499000,
                        "accountNumber": "0123456789"
                    },
                    "error": 0
                }
                """;

        PaymentWebhookNotification notification = adapter.parseAndVerifyWebhook(
                payload, headersJson(payload, timestamp));

        assertThat(notification.orderCode()).isEqualTo(1729482103948L);
        assertThat(notification.amount()).isEqualByComparingTo(BigDecimal.valueOf(499000));
        assertThat(notification.providerTransactionId()).isEqualTo("CASSO-12345");
        assertThat(notification.providerOrderId()).isNull();
        assertThat(notification.successful()).isTrue();
        assertThat(notification.eventTimestamp()).isNotNull();
        assertThat(notification.eventTimestamp().toEpochMilli()).isEqualTo(timestamp);
    }

    @Test
    @DisplayName("rejects a changed payload when its Casso signature no longer matches")
    void should_reject_changed_payload() throws Exception {
        long timestamp = System.currentTimeMillis();
        String originalPayload = """
                {"error":0,"data":{"id":12345,"description":"DH1729482103948","amount":499000}}
                """;
        String changedPayload = """
                {"error":0,"data":{"id":12345,"description":"DH1729482103948","amount":499001}}
                """;

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(
                changedPayload, headersJson(originalPayload, timestamp)))
                .isInstanceOf(InvalidSignatureException.class)
                .hasMessageContaining("signature is invalid");
    }

    @Test
    @DisplayName("rejects webhook when the Casso signing secret is missing")
    void should_reject_when_secret_is_missing() {
        properties.setWebhookSecret("");

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook("{\"error\":0,\"data\":{}}", "{}"))
                .isInstanceOf(InvalidSignatureException.class)
                .hasMessageContaining("secret is not configured");
    }

    @Test
    @DisplayName("matches Casso's published V2 signature format")
    void should_match_casso_published_signature_vector() {
        properties.setWebhookSecret("mgExMrjj4i7a1p8Cs6LmFbpCd8lbw4sSX4LZXPag7TKazeIogtR90tvWYTkwQbvs");
        vietQrProperties.setAccountNo("88888888");
        String payload = """
                {
                    "error": 0,
                    "data": {
                        "id": 0,
                        "reference": "MA_GIAO_DICH_THU_NGHIEM",
                        "description": "giao dich thu nghiem",
                        "amount": 599000,
                        "runningBalance": 25000000,
                        "transactionDateTime": "2024-10-03 15:06:37",
                        "accountNumber": "88888888",
                        "bankName": "VPBank",
                        "bankAbbreviation": "VPB",
                        "virtualAccountNumber": "",
                        "virtualAccountName": "",
                        "counterAccountName": "NGUYEN VAN A",
                        "counterAccountNumber": "8888888888",
                        "counterAccountBankId": "970415",
                        "counterAccountBankName": "VietinBank"
                    }
                }
                """;
        String headers = """
                {"X-Casso-Signature":"t=1727948258788,v1=ed0a4bd2e826d5cb69988cdb141e6c1a080e21f3b57eb72cd78192220042b9e7dde0868fc667faea8e224900fa7904e7c88dfa098032fb2d6b6996856e8b7ff3"}
                """;

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(payload, headers))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("missing a valid order code");
    }

    @Test
    @DisplayName("rejects a valid Casso notification from a different bank account")
    void should_reject_notification_from_unconfigured_account() throws Exception {
        long timestamp = System.currentTimeMillis();
        String payload = """
                {"error":0,"data":{"id":12345,"description":"DH1729482103948","amount":499000,"accountNumber":"9999999999"}}
                """;

        assertThatThrownBy(() -> adapter.parseAndVerifyWebhook(payload, headersJson(payload, timestamp)))
                .isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("account does not match");
    }

    private String headersJson(String payload, long timestamp) throws Exception {
        JsonNode root = objectMapper.readTree(payload);
        String canonicalPayload = objectMapper.writeValueAsString(sortObjectKeys(root));
        String signature = PaymentSignatureUtils.hmacSha512(timestamp + "." + canonicalPayload, WEBHOOK_SECRET);
        return objectMapper.writeValueAsString(
                Map.of("X-Casso-Signature", "t=" + timestamp + ",v1=" + signature));
    }

    private JsonNode sortObjectKeys(JsonNode node) {
        if (node.isObject()) {
            ObjectNode sorted = objectMapper.createObjectNode();
            List<String> keys = new ArrayList<>();
            node.fieldNames().forEachRemaining(keys::add);
            keys.sort(Comparator.naturalOrder());
            for (String key : keys) {
                sorted.set(key, sortObjectKeys(node.get(key)));
            }
            return sorted;
        }
        if (node.isArray()) {
            ArrayNode sorted = objectMapper.createArrayNode();
            for (JsonNode child : node) {
                sorted.add(sortObjectKeys(child));
            }
            return sorted;
        }
        return node;
    }
}
