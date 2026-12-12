package com.zcx.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 站内与邮件触达渠道配置；外部 SMTP 凭据只经环境变量注入，不写入代码或日志。 */
@Data
@Component
@ConfigurationProperties(prefix = "app.mail")
public class NotificationMailProperties {

    private boolean enabled = true;
    private String host = "";
    private int port = 25;
    private String username = "";
    private String password = "";
    private String from = "noreply@foodmarket.local";
    private String tlsMode = "NONE";
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 5000;
    private String publicBaseUrl = "http://127.0.0.1:5173";

    public boolean isConfigured() {
        return enabled && host != null && !host.isBlank() && port > 0;
    }
}
