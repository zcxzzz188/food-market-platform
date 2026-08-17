package com.zcx.security;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.ref.ExternalRefGenerator;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** 使用 JCA 实现 RS256 JWT，避免把未批准的认证库作为正式事实引入。 */
@Service
@ConditionalOnProperty(prefix = "security.jwt", name = "enabled", havingValue = "true")
public class JwtService {

    public static final long ACCESS_TTL_SECONDS = 15 * 60L;
    public static final long REFRESH_FAMILY_TTL_SECONDS = 7 * 24 * 60 * 60L;

    private final ObjectMapper objectMapper;
    private final JwtProperties properties;
    private final ExternalRefGenerator externalRefGenerator;
    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    @Autowired
    public JwtService(ObjectMapper objectMapper,
                      JwtProperties properties,
                      ExternalRefGenerator externalRefGenerator) {
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.externalRefGenerator = externalRefGenerator;
        this.privateKey = readPrivateKey(properties.getPrivateKey());
        this.publicKey = readPublicKey(properties.getPublicKey());
        validateKeySize(privateKey);
        validateKeySize(publicKey);
    }

    public JwtService(ObjectMapper objectMapper,
                      JwtProperties properties,
                      ExternalRefGenerator externalRefGenerator,
                      PrivateKey privateKey,
                      PublicKey publicKey) {
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.externalRefGenerator = externalRefGenerator;
        this.privateKey = privateKey;
        this.publicKey = publicKey;
        validateKeySize(privateKey);
        validateKeySize(publicKey);
    }

    public IssuedToken issueAccess(String accountRef, String familyRef, Instant now) {
        String jti = externalRefGenerator.generate("jti");
        Instant expiresAt = now.plusSeconds(ACCESS_TTL_SECONDS);
        Map<String, Object> claims = baseClaims(accountRef, familyRef, jti, now, expiresAt, "access");
        return new IssuedToken(sign(claims), jti, expiresAt);
    }

    public IssuedToken issueRefresh(String accountRef,
                                    String familyRef,
                                    Instant now,
                                    Instant absoluteExpiresAt) {
        String jti = externalRefGenerator.generate("jti");
        Map<String, Object> claims = baseClaims(accountRef, familyRef, jti, now,
                absoluteExpiresAt, "refresh");
        return new IssuedToken(sign(claims), jti, absoluteExpiresAt);
    }

    public AccessClaims validateAccess(String token, Instant now) {
        Map<String, Object> claims = parseAndVerify(token, now);
        requireTokenUse(claims, "access");
        return new AccessClaims(requiredRef(claims, "sub", "acct"),
                requiredRef(claims, "sid", "fam"), requiredRef(claims, "jti", "jti"),
                Instant.ofEpochSecond(number(claims, "exp")));
    }

    public RefreshClaims validateRefresh(String token, Instant now) {
        Map<String, Object> claims = parseAndVerify(token, now);
        requireTokenUse(claims, "refresh");
        return new RefreshClaims(requiredRef(claims, "sub", "acct"),
                requiredRef(claims, "sid", "fam"), requiredRef(claims, "jti", "jti"),
                Instant.ofEpochSecond(number(claims, "exp")));
    }

    private Map<String, Object> baseClaims(String accountRef,
                                            String familyRef,
                                            String jti,
                                            Instant issuedAt,
                                            Instant expiresAt,
                                            String tokenUse) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", properties.getIssuer());
        claims.put("aud", properties.getAudience());
        claims.put("sub", accountRef);
        claims.put("jti", jti);
        claims.put("sid", familyRef);
        claims.put("iat", issuedAt.getEpochSecond());
        claims.put("exp", expiresAt.getEpochSecond());
        claims.put("token_use", tokenUse);
        return claims;
    }

    private String sign(Map<String, Object> claims) {
        try {
            Map<String, Object> header = Map.of("alg", "RS256", "typ", "JWT", "kid", properties.getKeyId());
            String encodedHeader = encode(objectMapper.writeValueAsBytes(header));
            String encodedClaims = encode(objectMapper.writeValueAsBytes(claims));
            String signingInput = encodedHeader + "." + encodedClaims;
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey);
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signingInput + "." + encode(signature.sign());
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("JWT 载荷无法编码", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("JWT 签名失败", exception);
        }
    }

    private Map<String, Object> parseAndVerify(String token, Instant now) {
        if (token == null || token.isBlank()) {
            throw new JwtValidationException("token missing");
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            throw new JwtValidationException("token malformed");
        }
        try {
            Map<String, Object> header = objectMapper.readValue(
                    Base64.getUrlDecoder().decode(parts[0]), new TypeReference<>() { });
            if (!"RS256".equals(header.get("alg"))
                    || !"JWT".equals(header.get("typ"))
                    || !properties.getKeyId().equals(header.get("kid"))) {
                throw new JwtValidationException("token header rejected");
            }
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initVerify(publicKey);
            signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!signature.verify(Base64.getUrlDecoder().decode(parts[2]))) {
                throw new JwtValidationException("token signature rejected");
            }
            Map<String, Object> claims = objectMapper.readValue(
                    Base64.getUrlDecoder().decode(parts[1]), new TypeReference<>() { });
            if (!properties.getIssuer().equals(claims.get("iss"))
                    || !properties.getAudience().equals(claims.get("aud"))) {
                throw new JwtValidationException("token issuer rejected");
            }
            long issuedAt = number(claims, "iat");
            long expiresAt = number(claims, "exp");
            long current = now.getEpochSecond();
            if (issuedAt > current || expiresAt <= current || expiresAt <= issuedAt) {
                throw new JwtValidationException("token time rejected");
            }
            required(claims, "sub");
            required(claims, "jti");
            required(claims, "sid");
            return claims;
        } catch (JwtValidationException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new JwtValidationException("token rejected", exception);
        }
    }

    private void requireTokenUse(Map<String, Object> claims, String tokenUse) {
        if (!tokenUse.equals(claims.get("token_use"))) {
            throw new JwtValidationException("token use rejected");
        }
    }

    private static String required(Map<String, Object> claims, String name) {
        Object value = claims.get(name);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new JwtValidationException("required claim missing");
        }
        return text;
    }

    private static String requiredRef(Map<String, Object> claims, String name, String prefix) {
        String value = required(claims, name);
        if (!value.matches("^" + prefix + "_[0-9a-f]{32}$")) {
            throw new JwtValidationException("external reference rejected");
        }
        return value;
    }

    private static long number(Map<String, Object> claims, String name) {
        Object value = claims.get(name);
        if (!(value instanceof Number number)) {
            throw new JwtValidationException("numeric claim missing");
        }
        return number.longValue();
    }

    private static String encode(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static PrivateKey readPrivateKey(String pem) {
        try {
            byte[] bytes = decodePem(pem, "PRIVATE KEY");
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(bytes));
        } catch (Exception exception) {
            throw new IllegalStateException("JWT 私钥未正确配置", exception);
        }
    }

    private static PublicKey readPublicKey(String pem) {
        try {
            byte[] bytes = decodePem(pem, "PUBLIC KEY");
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(bytes));
        } catch (Exception exception) {
            throw new IllegalStateException("JWT 公钥未正确配置", exception);
        }
    }

    private static byte[] decodePem(String pem, String label) {
        if (pem == null || pem.isBlank()) {
            throw new IllegalArgumentException("PEM missing");
        }
        String normalized = pem.replace("\\n", "\n").replace("-----BEGIN " + label + "-----", "")
                .replace("-----END " + label + "-----", "").replaceAll("\\s", "");
        return Base64.getDecoder().decode(normalized);
    }

    private static void validateKeySize(java.security.Key key) {
        int bits;
        if (key instanceof RSAPrivateKey rsaPrivateKey) {
            bits = rsaPrivateKey.getModulus().bitLength();
        } else if (key instanceof RSAPublicKey rsaPublicKey) {
            bits = rsaPublicKey.getModulus().bitLength();
        } else {
            throw new IllegalStateException("JWT 密钥必须是 RSA 密钥");
        }
        if (bits < 2048) {
            throw new IllegalStateException("JWT RSA 密钥长度不足 2048 bit");
        }
    }

    public record IssuedToken(String value, String jti, Instant expiresAt) {
    }

    public record AccessClaims(String accountRef, String familyRef, String jti, Instant expiresAt) {
    }

    public record RefreshClaims(String accountRef, String familyRef, String jti, Instant expiresAt) {
    }

    public static class JwtValidationException extends RuntimeException {

        public JwtValidationException(String message) {
            super(message);
        }

        public JwtValidationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
