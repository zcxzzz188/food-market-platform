package com.zcx.service.merchant.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** HTTP 故障注入；不冒充真实 OCR/DeepSeek 验证。 */
class CertificateAiClientTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;
    private ExecutorService executor;
    private final List<CertificateAiClient.Input> inputs = List.of(new CertificateAiClient.Input(
            "mat_" + "1".repeat(32), "BUSINESS_LICENSE", "s3://test/obj_" + "2".repeat(32), "3".repeat(64)));

    @AfterEach
    void close() {
        if (server != null) {
            server.stop(0);
            executor.shutdownNow();
        }
    }

    @Test
    void validCandidateAlwaysAwaitsHumanAndSendsOnlyControlledReferences() throws Exception {
        CertificateAiClient client = serve(200, response("通过", 0.95).toString(), 0, 0, 3000);
        CertificateAiClient.Outcome result = client.verify("mer_" + "4".repeat(32), "scert_" + "5".repeat(32), inputs);
        assertEquals("PENDING_MANUAL", result.state());
        assertEquals("PYTHON_AI_SERVICE", result.provider());
        assertFalse(result.unofficialSimulation());
        assertEquals("通过", mapper.readTree(result.candidateJson()).get(0).path("result").path("conclusion").asText());
        assertFalse(result.candidateJson().contains("s3://"));
    }

    @Test
    void lowConfidenceRetainsCandidateAndTransfersToHuman() throws Exception {
        CertificateAiClient client = serve(200, response("需人工", 0.5).toString(), 0, 0, 3000);
        assertEquals("LOW_CONFIDENCE", client.verify("merchant", "submission", inputs).state());
    }

    @Test
    void conflictingRulesTransferToHuman() throws Exception {
        ObjectNode body = response("需人工", 0.95);
        body.putArray("reasons").add("起止日期冲突，需人工核对");
        CertificateAiClient client = serve(200, body.toString(), 0, 0, 3000);
        assertEquals("CONFLICT", client.verify("merchant", "submission", inputs).state());
    }

    @Test
    void pythonDegradationRetainsActualResponse() throws Exception {
        ObjectNode body = response("需人工", 0);
        body.putNull("fields");
        body.putArray("rules");
        CertificateAiClient client = serve(200, body.toString(), 0, 0, 3000);
        CertificateAiClient.Outcome result = client.verify("merchant", "submission", inputs);
        assertEquals("FAILED", result.state());
        assertEquals("PYTHON_AI_SERVICE", result.provider());
        assertTrue(result.candidateJson().contains("需人工"));
    }

    @Test
    void httpFailureDoesNotLeakUpstreamError() throws Exception {
        CertificateAiClient client = serve(503, "secret upstream error", 0, 0, 3000);
        CertificateAiClient.Outcome result = client.verify("merchant", "submission", inputs);
        assertEquals("FAILED", result.state());
        assertEquals("LOCAL_UNVERIFIED_FALLBACK", result.provider());
        assertFalse(result.reason().contains("secret"));
    }

    @Test
    void headerTimeoutFallsBackWithoutRetry() throws Exception {
        CertificateAiClient client = serve(200, response("通过", 0.95).toString(), 400, 0, 100);
        assertTrue(client.verify("merchant", "submission", inputs).reason().contains("超时"));
    }

    @Test
    void bodyTimeoutAlsoFallsBack() throws Exception {
        CertificateAiClient client = serve(200, response("通过", 0.95).toString(), 0, 400, 100);
        assertTrue(client.verify("merchant", "submission", inputs).reason().contains("超时"));
    }

    @Test
    void invalidOrOversizedResponseFallsBack() throws Exception {
        CertificateAiClient client = serve(200, "x".repeat(256 * 1024 + 1), 0, 0, 3000);
        assertEquals("FAILED", client.verify("merchant", "submission", inputs).state());
    }

    @Test
    void missingConfigurationPreservesLocalFallback() {
        CertificateAiClient client = new CertificateAiClient(mapper, "", 1000, new BigDecimal("0.8"));
        assertEquals("LOCAL_UNVERIFIED_FALLBACK", client.verify("merchant", "submission", inputs).provider());
    }

    @Test
    void malformedCandidateFallsBack() throws Exception {
        ObjectNode body = response("通过", 0.95);
        body.remove("fields");
        CertificateAiClient client = serve(200, body.toString(), 0, 0, 3000);
        assertEquals("FAILED", client.verify("merchant", "submission", inputs).state());
    }

    @Test
    void sendsInternalServiceAuthHeaderAndFallsBackWhenRejected() throws Exception {
        String expectedToken = "unit-test-internal-service-token";
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newSingleThreadExecutor();
        server.setExecutor(executor);
        server.createContext("/api/v1/verify", exchange -> {
            try {
                String actual = exchange.getRequestHeaders().getFirst(CertificateAiClient.INTERNAL_AUTH_HEADER);
                if (!expectedToken.equals(actual)) {
                    byte[] denied = "{\"detail\":\"unauthorized\"}".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(401, denied.length);
                    exchange.getResponseBody().write(denied);
                    return;
                }
                byte[] ok = response("通过", 0.95).toString().getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, ok.length);
                exchange.getResponseBody().write(ok);
            } finally {
                exchange.close();
            }
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();

        CertificateAiClient authed = new CertificateAiClient(mapper, url, 3000, new BigDecimal("0.8"), expectedToken);
        assertEquals("PENDING_MANUAL", authed.verify("mer_" + "4".repeat(32), "scert_" + "5".repeat(32), inputs).state());

        CertificateAiClient anonymous = new CertificateAiClient(mapper, url, 3000, new BigDecimal("0.8"), "");
        CertificateAiClient.Outcome rejected = anonymous.verify("mer_" + "4".repeat(32), "scert_" + "5".repeat(32), inputs);
        assertEquals("FAILED", rejected.state());
        assertEquals("LOCAL_UNVERIFIED_FALLBACK", rejected.provider());
    }

    private CertificateAiClient serve(int code, String body, int headerDelay, int bodyDelay, long timeout) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newSingleThreadExecutor();
        server.setExecutor(executor);
        server.createContext("/api/v1/verify", exchange -> {
            try {
                assertEquals(4, mapper.readTree(exchange.getRequestBody()).size());
                Thread.sleep(headerDelay);
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(code, bytes.length);
                Thread.sleep(bodyDelay);
                exchange.getResponseBody().write(bytes);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        return new CertificateAiClient(mapper, "http://127.0.0.1:" + server.getAddress().getPort(), timeout, new BigDecimal("0.8"));
    }

    private ObjectNode response(String conclusion, double confidence) {
        ObjectNode response = mapper.createObjectNode().put("conclusion", conclusion).put("confidence", confidence);
        response.putArray("reasons").add("仅辅助，须人工复核");
        response.set("fields", mapper.valueToTree(Map.of("name", "测试", "document_number", "TEST",
                "holder", "测试人", "address", "测试地址", "business_scope", "食品",
                "valid_from", "2026-01-01", "valid_until", "2099-12-31", "long_term", false,
                "issuing_authority", "虚构测试")));
        ArrayNode rules = response.putArray("rules");
        for (String name : List.of("required_fields", "validity", "food_scope")) {
            rules.addObject().put("name", name).put("passed", true).put("reason", "测试规则");
        }
        return response;
    }
}
