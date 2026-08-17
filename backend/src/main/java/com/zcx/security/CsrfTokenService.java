package com.zcx.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** 绑定 Refresh family 的签名 double-submit CSRF Token。 */
@Service
@ConditionalOnProperty(prefix = "security.jwt", name = "enabled", havingValue = "true")
public class CsrfTokenService {

    private final byte[] secret;
    private final SecureRandom secureRandom = new SecureRandom();

    public CsrfTokenService(JwtProperties properties) {
        if (properties.getCsrfSecret() == null || properties.getCsrfSecret().length() < 32) {
            throw new IllegalStateException("CSRF 签名密钥必须由外部配置注入且至少 32 字符");
        }
        this.secret = properties.getCsrfSecret().getBytes(StandardCharsets.UTF_8);
    }

    public String issue(String familyRef) {
        byte[] random = new byte[32];
        secureRandom.nextBytes(random);
        String payload = familyRef + ":" + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        return payload + "." + sign(payload);
    }

    public boolean matches(String cookieValue, String headerValue, String familyRef) {
        if (cookieValue == null || headerValue == null || !MessageDigest.isEqual(
                cookieValue.getBytes(StandardCharsets.UTF_8), headerValue.getBytes(StandardCharsets.UTF_8))) {
            return false;
        }
        int separator = cookieValue.lastIndexOf('.');
        if (separator <= 0 || separator == cookieValue.length() - 1) {
            return false;
        }
        String payload = cookieValue.substring(0, separator);
        String signature = cookieValue.substring(separator + 1);
        return payload.startsWith(familyRef + ":")
                && MessageDigest.isEqual(sign(payload).getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8));
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("CSRF 签名失败", exception);
        }
    }
}
