package com.zcx.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Refresh/CSRF Cookie 的安全属性。 */
@Data
@ConfigurationProperties(prefix = "security.cookie")
public class CookieProperties {

    private boolean localProfile;
    private boolean secure = true;
    private String path = "/api/v1/auth";
    private String csrfPath = "/";
}
