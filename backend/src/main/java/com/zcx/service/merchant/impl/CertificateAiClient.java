package com.zcx.service.merchant.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 只交换受控证照引用与辅助候选，不产生认证结论。 */
@Component
public class CertificateAiClient {
    public static final String INTERNAL_AUTH_HEADER = "X-Internal-Service-Token";
    private static final int MAX_RESPONSE_BYTES = 256 * 1024;
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String baseUrl;
    private final long timeoutMs;
    private final BigDecimal minimumConfidence;
    private final String authToken;

    @Autowired
    public CertificateAiClient(ObjectMapper mapper,
            @Value("${app.ai-service.base-url:${APP_AI_SERVICE_BASE_URL:}}") String baseUrl,
            @Value("${app.ai-service.timeout-ms:${APP_AI_SERVICE_TIMEOUT_MS:65000}}") long timeoutMs,
            @Value("${app.ai-service.min-confidence:${APP_AI_SERVICE_MIN_CONFIDENCE:0.8}}") BigDecimal minimumConfidence,
            @Value("${app.ai-service.auth-token:${APP_AI_SERVICE_AUTH_TOKEN:}}") String authToken) {
        this.mapper = mapper;
        this.baseUrl = baseUrl.strip().replaceAll("/+$", "");
        this.timeoutMs = timeoutMs;
        this.minimumConfidence = minimumConfidence;
        this.authToken = authToken == null ? "" : authToken.strip();
        if (timeoutMs <= 0 || minimumConfidence.compareTo(BigDecimal.ZERO) < 0
                || minimumConfidence.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("AI 超时或置信度配置无效。");
        }
    }

    /** 兼容既有 4 参单测构造器。 */
    public CertificateAiClient(ObjectMapper mapper, String baseUrl, long timeoutMs, BigDecimal minimumConfidence) {
        this(mapper, baseUrl, timeoutMs, minimumConfidence, "");
    }

    public Outcome verify(String merchantRef, String submissionRef, List<Input> inputs) {
        ArrayNode documents = mapper.createArrayNode();
        if (baseUrl.isBlank() || inputs.isEmpty()) {
            return fallback(documents, "AI 未配置或本次无适用证照，已转人工。", "LOCAL_UNVERIFIED_FALLBACK");
        }
        long deadline = System.nanoTime() + Duration.ofMillis(timeoutMs).toNanos();
        BigDecimal confidence = BigDecimal.ONE;
        String state = "PENDING_MANUAL";
        try {
            URI endpoint = URI.create(baseUrl + "/api/v1/verify");
            if (!Set.of("http", "https").contains(endpoint.getScheme()) || endpoint.getHost() == null
                    || endpoint.getUserInfo() != null || endpoint.getQuery() != null || endpoint.getFragment() != null) {
                throw new IllegalArgumentException("AI 地址配置无效。");
            }
            for (Input input : inputs) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    throw new HttpTimeoutException("AI 总调用超时");
                }
                String body = mapper.writeValueAsString(Map.of("source", input.source(),
                        "certificateType", input.certificateType(), "merchantRef", merchantRef,
                        "submissionRef", submissionRef));
                HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(endpoint).timeout(Duration.ofNanos(remaining))
                        .header("Content-Type", "application/json");
                if (!authToken.isEmpty()) {
                    reqBuilder.header(INTERNAL_AUTH_HEADER, authToken);
                }
                HttpRequest request = reqBuilder.POST(HttpRequest.BodyPublishers.ofString(body)).build();
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                CompletableFuture<HttpResponse<Void>> pending = client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArrayConsumer(
                        chunk -> chunk.ifPresent(bytes -> {
                            if (buffer.size() + bytes.length > MAX_RESPONSE_BYTES) {
                                throw new IllegalArgumentException("AI 响应超限");
                            }
                            buffer.writeBytes(bytes);
                        })));
                HttpResponse<Void> response;
                try {
                    response = pending.get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                } catch (TimeoutException exception) {
                    pending.cancel(true);
                    throw new HttpTimeoutException("AI 完整响应超时");
                } catch (InterruptedException exception) {
                    pending.cancel(true);
                    throw exception;
                } catch (ExecutionException exception) {
                    if (exception.getCause() instanceof IOException ioException) {
                        throw ioException;
                    }
                    throw new IOException("AI 响应读取失败", exception);
                }
                if (response.statusCode() != 200) {
                    return fallback(documents, "AI HTTP 调用失败，已转人工。", "LOCAL_UNVERIFIED_FALLBACK");
                }
                JsonNode result = mapper.readTree(buffer.toByteArray());
                validate(result);
                documents.add(mapper.createObjectNode().put("materialRef", input.materialRef())
                        .put("certificateType", input.certificateType()).set("result", result));
                confidence = confidence.min(result.get("confidence").decimalValue());
                if ("需人工".equals(result.get("conclusion").asText()) && confidence.signum() == 0) {
                    state = "FAILED";
                } else if (!"FAILED".equals(state) && (result.get("reasons").toString().contains("冲突")
                        || result.get("rules").toString().contains("冲突"))) {
                    state = "CONFLICT";
                } else if (!Set.of("FAILED", "CONFLICT").contains(state)
                        && confidence.compareTo(minimumConfidence) < 0) {
                    state = "LOW_CONFIDENCE";
                }
            }
            return new Outcome(state, "PYTHON_AI_SERVICE", documents.toString(), confidence,
                    "AI 仅辅助且未官方验真，须由审核员人工核对。", false);
        } catch (HttpTimeoutException exception) {
            return fallback(documents, "AI HTTP 调用超时，已转人工。", "LOCAL_UNVERIFIED_FALLBACK");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return fallback(documents, "AI HTTP 调用中断，已转人工。", "LOCAL_UNVERIFIED_FALLBACK");
        } catch (IOException | IllegalArgumentException exception) {
            return fallback(documents, "AI 调用失败或响应契约无效，已转人工。", "LOCAL_UNVERIFIED_FALLBACK");
        }
    }

    private void validate(JsonNode value) throws IOException {
        if (value == null || !value.isObject() || !value.path("conclusion").isTextual()
                || !Set.of("通过", "不通过", "需人工").contains(value.path("conclusion").asText())
                || !value.path("reasons").isArray() || value.path("reasons").isEmpty()
                || !value.has("fields") || !(value.get("fields").isNull() || value.get("fields").isObject())
                || !value.path("confidence").isNumber() || !Double.isFinite(value.path("confidence").asDouble())
                || value.path("confidence").decimalValue().compareTo(BigDecimal.ZERO) < 0
                || value.path("confidence").decimalValue().compareTo(BigDecimal.ONE) > 0
                || !value.path("rules").isArray()) {
            throw new IOException("AI 响应契约无效");
        }
        if (value.size() != 5) {
            throw new IOException("AI 响应字段不在契约内");
        }
        if (value.get("fields").isObject()) {
            Set<String> names = Set.of("name", "document_number", "holder", "address", "business_scope",
                    "valid_from", "valid_until", "long_term", "issuing_authority");
            if (value.get("fields").size() != names.size()) {
                throw new IOException("AI 提取字段不在契约内");
            }
            for (String name : names) {
                JsonNode field = value.get("fields").get(name);
                if (field == null || !(field.isNull() || ("long_term".equals(name) ? field.isBoolean() : field.isTextual()))) {
                    throw new IOException("AI 提取字段类型无效");
                }
            }
        }
        for (JsonNode reason : value.get("reasons")) {
            if (!reason.isTextual()) {
                throw new IOException("AI 原因类型无效");
            }
        }
        for (JsonNode rule : value.get("rules")) {
            if (!Set.of("required_fields", "validity", "food_scope").contains(rule.path("name").asText())
                    || !rule.path("passed").isBoolean() || !rule.path("reason").isTextual()) {
                throw new IOException("AI 规则类型无效");
            }
        }
        if (!"需人工".equals(value.get("conclusion").asText()) && value.get("fields").isNull()) {
            throw new IOException("AI 缺少提取字段");
        }
        if (!"需人工".equals(value.get("conclusion").asText())) {
            Set<String> ruleNames = new java.util.HashSet<>();
            value.get("rules").forEach(rule -> ruleNames.add(rule.get("name").asText()));
            if (value.get("rules").size() != 3 || ruleNames.size() != 3) {
                throw new IOException("AI 规则不完整");
            }
        }
    }

    private Outcome fallback(ArrayNode documents, String reason, String provider) {
        return new Outcome("FAILED", provider, documents.isEmpty() ? "{}" : documents.toString(),
                BigDecimal.ZERO, reason, true);
    }

    public record Input(String materialRef, String certificateType, String source, String sha256) { }

    public record Outcome(String state, String provider, String candidateJson, BigDecimal confidence,
                          String reason, boolean unofficialSimulation) { }
}
