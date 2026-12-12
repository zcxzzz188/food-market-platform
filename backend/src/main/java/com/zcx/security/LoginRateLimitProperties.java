package com.zcx.security;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 登录接口防爆破限流参数：按账号连续失败次数与来源 IP 频次双重约束。 */
@Data
@ConfigurationProperties(prefix = "security.login-rate-limit")
public class LoginRateLimitProperties {

    private boolean enabled = true;
    private int maxFailuresPerAccount = 5;
    private long accountWindowSeconds = 300L;
    private int maxAttemptsPerIp = 60;
    private long ipWindowSeconds = 60L;
    /** 默认不信任转发头；仅当部署于受信任反向代理之后并配置 trustedProxies 时开启。 */
    private boolean trustForwardedFor = false;
    /** 受信任反向代理名单，支持精确 IPv4/IPv6、CIDR 网段或内部代理主机名（如 frontend）。 */
    private List<String> trustedProxies = new ArrayList<>();
}
