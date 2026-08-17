package com.zcx.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** JWT 密钥和固定生命周期配置；密钥只从受控外部配置注入。 */
@Data
@ConfigurationProperties(prefix = "security.jwt")
public class JwtProperties {

    private boolean enabled;
    private String issuer = "food-market-platform";
    private String audience = "food-market-platform";
    private String keyId = "primary";
    private String privateKey;
    private String publicKey;
    private String csrfSecret;
}
