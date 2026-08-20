package com.zcx.service.objectstorage;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/** 使用 JDK HttpClient 的最小 S3 Signature V4 私有对象适配器。 */
@Component
@Lazy
public class S3CompatibleObjectStore implements PrivateObjectStore {

    private static final String SERVICE = "s3";
    private static final DateTimeFormatter AMZ_DATE =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter SHORT_DATE =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    private static final HexFormat HEX = HexFormat.of();

    private final HttpClient client;
    private final String endpoint;
    private final String bucket;
    private final String accessKey;
    private final String secretKey;
    private final String region;
    private volatile boolean bucketReady;

    public S3CompatibleObjectStore(
            @Value("${app.object-storage.endpoint:}") String endpoint,
            @Value("${app.object-storage.bucket:food-market-platform-private}") String bucket,
            @Value("${app.object-storage.access-key:}") String accessKey,
            @Value("${app.object-storage.secret-key:}") String secretKey,
            @Value("${app.object-storage.region:us-east-1}") String region) {
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        this.endpoint = trimEndpoint(endpoint);
        this.bucket = bucket;
        this.accessKey = accessKey;
        this.secretKey = secretKey;
        this.region = region;
    }

    @Override
    public StoredObject put(String objectRef, byte[] content, String mime) {
        requireConfigured();
        if (content == null || content.length == 0) {
            throw new ObjectStoreException("对象内容为空");
        }
        ensureBucket();
        String sha256 = sha256(content);
        HttpResponse<InputStream> response = send("PUT", objectUri(objectRef), content,
                mime, sha256, HttpResponse.BodyHandlers.ofInputStream());
        closeBody(response.body());
        requireSuccess(response.statusCode(), "对象上传失败");
        return new StoredObject(objectRef, mime, content.length, sha256, null);
    }

    @Override
    public StoredObject head(String objectRef) {
        requireConfigured();
        HttpResponse<InputStream> response = send("HEAD", objectUri(objectRef), new byte[0],
                null, emptySha256(), HttpResponse.BodyHandlers.ofInputStream());
        closeBody(response.body());
        requireSuccess(response.statusCode(), "对象不存在或不可读取");
        long size = response.headers().firstValueAsLong("content-length").orElse(0L);
        String mime = response.headers().firstValue("content-type").orElse("application/octet-stream");
        String sha256 = response.headers().firstValue("x-amz-meta-sha256").orElse(null);
        return new StoredObject(objectRef, mime, size, sha256, null);
    }

    @Override
    public StoredObject read(String objectRef) {
        requireConfigured();
        HttpResponse<InputStream> response = send("GET", objectUri(objectRef), new byte[0],
                null, emptySha256(), HttpResponse.BodyHandlers.ofInputStream());
        requireSuccess(response.statusCode(), "对象读取失败");
        long size = response.headers().firstValueAsLong("content-length").orElse(0L);
        String mime = response.headers().firstValue("content-type").orElse("application/octet-stream");
        return new StoredObject(objectRef, mime, size, null, response.body());
    }

    @Override
    public void delete(String objectRef) {
        requireConfigured();
        HttpResponse<InputStream> response = send("DELETE", objectUri(objectRef), new byte[0],
                null, emptySha256(), HttpResponse.BodyHandlers.ofInputStream());
        closeBody(response.body());
        if (response.statusCode() != 404) {
            requireSuccess(response.statusCode(), "对象删除失败");
        }
    }

    private void ensureBucket() {
        if (bucketReady) {
            return;
        }
        synchronized (this) {
            if (bucketReady) {
                return;
            }
            HttpResponse<InputStream> response = send("PUT", bucketUri(), new byte[0],
                    null, emptySha256(), HttpResponse.BodyHandlers.ofInputStream());
            closeBody(response.body());
            if (response.statusCode() != 200 && response.statusCode() != 201
                    && response.statusCode() != 204 && response.statusCode() != 409) {
                throw new ObjectStoreException("对象存储桶不可用");
            }
            bucketReady = true;
        }
    }

    private <T> HttpResponse<T> send(String method,
                                     URI uri,
                                     byte[] content,
                                     String mime,
                                     String payloadHash,
                                     HttpResponse.BodyHandler<T> handler) {
        try {
            Instant now = Instant.now();
            String amzDate = AMZ_DATE.format(now);
            String shortDate = SHORT_DATE.format(now);
            Map<String, String> headers = new TreeMap<>();
            headers.put("host", uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : ""));
            headers.put("x-amz-content-sha256", payloadHash);
            headers.put("x-amz-date", amzDate);
            if (mime != null) {
                headers.put("content-type", mime);
            }
            if ("PUT".equals(method) && content.length > 0) {
                headers.put("x-amz-meta-sha256", payloadHash);
            }
            String canonicalHeaders = headers.entrySet().stream()
                    .map(entry -> entry.getKey() + ":" + entry.getValue().trim() + "\n")
                    .reduce("", String::concat);
            String signedHeaders = String.join(";", headers.keySet());
            String canonicalRequest = method + "\n"
                    + uri.getRawPath() + "\n\n"
                    + canonicalHeaders + "\n"
                    + signedHeaders + "\n"
                    + payloadHash;
            String scope = shortDate + "/" + region + "/" + SERVICE + "/aws4_request";
            String stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + scope + "\n"
                    + sha256(canonicalRequest.getBytes(StandardCharsets.UTF_8));
            String signature = HEX.formatHex(hmac(signingKey(shortDate), stringToSign));
            String authorization = "AWS4-HMAC-SHA256 Credential=" + accessKey + "/" + scope
                    + ", SignedHeaders=" + signedHeaders + ", Signature=" + signature;
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(30))
                    .header("x-amz-content-sha256", payloadHash)
                    .header("x-amz-date", amzDate)
                    .header("Authorization", authorization);
            if (mime != null) {
                builder.header("Content-Type", mime);
            }
            if ("PUT".equals(method) && content.length > 0) {
                builder.header("x-amz-meta-sha256", payloadHash);
            }
            if ("PUT".equals(method) && content.length > 0) {
                builder.method(method, HttpRequest.BodyPublishers.ofByteArray(content));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            return client.send(builder.build(), handler);
        } catch (IOException exception) {
            throw new ObjectStoreException("对象存储不可用", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ObjectStoreException("对象存储请求被中断", exception);
        }
    }

    private URI bucketUri() {
        return URI.create(endpoint + "/" + bucket);
    }

    private URI objectUri(String objectRef) {
        if (objectRef == null || !objectRef.matches("obj_[0-9a-f]{32}")) {
            throw new ObjectStoreException("对象引用无效");
        }
        return URI.create(endpoint + "/" + bucket + "/" + objectRef);
    }

    private byte[] signingKey(String shortDate) {
        byte[] dateKey = hmac(("AWS4" + secretKey).getBytes(StandardCharsets.UTF_8), shortDate);
        byte[] regionKey = hmac(dateKey, region);
        byte[] serviceKey = hmac(regionKey, SERVICE);
        return hmac(serviceKey, "aws4_request");
    }

    private byte[] hmac(byte[] key, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new ObjectStoreException("对象请求签名失败", exception);
        }
    }

    private String sha256(byte[] content) {
        try {
            return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception exception) {
            throw new ObjectStoreException("对象摘要计算失败", exception);
        }
    }

    private String emptySha256() {
        return sha256(new byte[0]);
    }

    private void requireConfigured() {
        if (endpoint.isBlank() || bucket.isBlank() || accessKey.isBlank() || secretKey.isBlank()) {
            throw new ObjectStoreException("对象存储配置缺失");
        }
    }

    private void requireSuccess(int status, String message) {
        if (status < 200 || status >= 300) {
            throw new ObjectStoreException(message);
        }
    }

    private void closeBody(InputStream body) {
        if (body != null) {
            try {
                body.close();
            } catch (IOException exception) {
                throw new ObjectStoreException("对象响应关闭失败", exception);
            }
        }
    }

    private String trimEndpoint(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
