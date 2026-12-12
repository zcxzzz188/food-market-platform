package com.zcx.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** T138/T145 登录限流单元测试：账号连续失败限流、来源 IP 信任边界防伪造、Redis 优先与异常降级内存窗口。 */
class LoginRateLimiterTest {

    @Test
    void blocksAccountAfterConsecutiveFailuresAndClearsOnSuccess() {
        LoginRateLimitProperties props = new LoginRateLimitProperties();
        props.setMaxFailuresPerAccount(3);
        props.setAccountWindowSeconds(120);
        props.setMaxAttemptsPerIp(100);
        LoginRateLimiter limiter = new LoginRateLimiter(props, emptyProvider());

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("127.0.0.1");

        assertTrue(limiter.checkBeforeLogin(req, "demo-user").allowed());
        limiter.recordFailure("demo-user");
        limiter.recordFailure("demo-user");
        assertTrue(limiter.checkBeforeLogin(req, "demo-user").allowed());
        limiter.recordFailure("demo-user");

        // 第 4 次尝试被账号失败窗口拦截（忽略大小写）
        LoginRateLimiter.Decision blocked = limiter.checkBeforeLogin(req, "DEMO-USER");
        assertFalse(blocked.allowed());
        assertEquals("ACCOUNT_FAILURE_LIMIT", blocked.reason());
        assertTrue(blocked.retryAfterSeconds() >= 1);

        // 其他账号不受该账号失败计数影响
        assertTrue(limiter.checkBeforeLogin(req, "other-user").allowed());

        // 登录成功清理失败计数后恢复放行
        limiter.clearFailures("demo-user");
        assertTrue(limiter.checkBeforeLogin(req, "demo-user").allowed());
    }

    @Test
    void ignoresSpoofedForwardedHeadersWhenDirectClientOrUntrustedProxy() {
        // 默认配置下不信任任何转发头
        LoginRateLimitProperties defaultProps = new LoginRateLimitProperties();
        defaultProps.setMaxAttemptsPerIp(2);
        defaultProps.setIpWindowSeconds(60);
        defaultProps.setMaxFailuresPerAccount(10);
        assertFalse(defaultProps.isTrustForwardedFor());

        LoginRateLimiter defaultLimiter = new LoginRateLimiter(defaultProps, emptyProvider());
        MockHttpServletRequest req1 = new MockHttpServletRequest();
        req1.setRemoteAddr("172.19.0.1");
        req1.addHeader("X-Forwarded-For", "198.51.100.70");
        req1.addHeader("X-Real-IP", "198.51.100.70");
        assertEquals("172.19.0.1", defaultLimiter.resolveClientIp(req1));
        assertTrue(defaultLimiter.checkBeforeLogin(req1, "u1").allowed());

        MockHttpServletRequest req2 = new MockHttpServletRequest();
        req2.setRemoteAddr("172.19.0.1");
        req2.addHeader("X-Forwarded-For", "198.51.100.71");
        req2.addHeader("X-Real-IP", "198.51.100.72");
        assertEquals("172.19.0.1", defaultLimiter.resolveClientIp(req2));
        assertTrue(defaultLimiter.checkBeforeLogin(req2, "u2").allowed());

        // 触发阈值后继续修改 X-Forwarded-For / X-Real-IP 仍必须命中 IP_RATE_LIMIT
        MockHttpServletRequest req3 = new MockHttpServletRequest();
        req3.setRemoteAddr("172.19.0.1");
        req3.addHeader("X-Forwarded-For", "198.51.100.73");
        req3.addHeader("X-Real-IP", "198.51.100.74");
        LoginRateLimiter.Decision blocked = defaultLimiter.checkBeforeLogin(req3, "u3");
        assertFalse(blocked.allowed());
        assertEquals("IP_RATE_LIMIT", blocked.reason());

        // 即便开启 trustForwardedFor，未命中 trustedProxies（包括网关 172.19.0.1 或名单为空）也必须忽略伪造头
        LoginRateLimitProperties proxyProps = new LoginRateLimitProperties();
        proxyProps.setTrustForwardedFor(true);
        proxyProps.setTrustedProxies(List.of("172.19.0.7"));
        proxyProps.setMaxAttemptsPerIp(1);
        proxyProps.setIpWindowSeconds(60);
        LoginRateLimiter strictLimiter = new LoginRateLimiter(proxyProps, emptyProvider());

        MockHttpServletRequest directGatewayReq = new MockHttpServletRequest();
        directGatewayReq.setRemoteAddr("172.19.0.1");
        directGatewayReq.addHeader("X-Forwarded-For", "203.0.113.88");
        assertEquals("172.19.0.1", strictLimiter.resolveClientIp(directGatewayReq));
        assertTrue(strictLimiter.checkBeforeLogin(directGatewayReq, "u4").allowed());

        MockHttpServletRequest directGatewaySpoof = new MockHttpServletRequest();
        directGatewaySpoof.setRemoteAddr("172.19.0.1");
        directGatewaySpoof.addHeader("X-Forwarded-For", "203.0.113.89");
        assertFalse(strictLimiter.checkBeforeLogin(directGatewaySpoof, "u5").allowed());

        LoginRateLimitProperties emptyListProps = new LoginRateLimitProperties();
        emptyListProps.setTrustForwardedFor(true);
        emptyListProps.setTrustedProxies(List.of());
        LoginRateLimiter emptyListLimiter = new LoginRateLimiter(emptyListProps, emptyProvider());
        assertEquals("172.19.0.7", emptyListLimiter.resolveClientIp(proxyRequest("172.19.0.7", "203.0.113.10")));
    }

    @Test
    void usesRightmostUntrustedIpWhenRequestComesFromTrustedProxy() {
        LoginRateLimitProperties props = new LoginRateLimitProperties();
        props.setTrustForwardedFor(true);
        props.setTrustedProxies(List.of("172.19.0.0/24", "10.0.0.2"));
        props.setMaxAttemptsPerIp(2);
        props.setIpWindowSeconds(60);
        props.setMaxFailuresPerAccount(10);
        LoginRateLimiter limiter = new LoginRateLimiter(props, emptyProvider());

        // 客户端伪造最左值，多级代理链尾部为受信任代理，必须从右向左取最右侧非代理真实 IP 203.0.113.10
        MockHttpServletRequest first = new MockHttpServletRequest();
        first.setRemoteAddr("::ffff:172.19.0.7");
        first.addHeader("X-Forwarded-For", "198.51.100.70");
        first.addHeader("X-Forwarded-For", "203.0.113.10, 10.0.0.2");
        assertEquals("203.0.113.10", limiter.resolveClientIp(first));
        assertTrue(limiter.checkBeforeLogin(first, "u1").allowed());

        // 同一客户端仅篡改最左伪造值后继续请求，仍命中同一真实 IP 203.0.113.10
        MockHttpServletRequest second = proxyRequest("172.19.0.7", "198.51.100.71, 203.0.113.10, 172.19.0.8");
        assertEquals("203.0.113.10", limiter.resolveClientIp(second));
        assertTrue(limiter.checkBeforeLogin(second, "u2").allowed());

        MockHttpServletRequest third = proxyRequest("172.19.0.7", "198.51.100.72, 203.0.113.10");
        LoginRateLimiter.Decision blocked = limiter.checkBeforeLogin(third, "u3");
        assertFalse(blocked.allowed());
        assertEquals("IP_RATE_LIMIT", blocked.reason());
        assertTrue(blocked.retryAfterSeconds() >= 1);

        // 另一位合法客户端经同一受信任代理访问，独立计数不受影响
        MockHttpServletRequest otherClient = proxyRequest("172.19.0.7", "203.0.113.11");
        assertEquals("203.0.113.11", limiter.resolveClientIp(otherClient));
        assertTrue(limiter.checkBeforeLogin(otherClient, "u4").allowed());
    }

    @Test
    void isolatesDifferentLegitimateClientsBehindTrustedProxyHost() {
        LoginRateLimitProperties props = new LoginRateLimitProperties();
        props.setTrustForwardedFor(true);
        props.setTrustedProxies(List.of("frontend"));
        props.setMaxAttemptsPerIp(1);
        props.setIpWindowSeconds(60);

        AtomicInteger lookupCount = new AtomicInteger();
        LoginRateLimiter limiter = new LoginRateLimiter(props, emptyProvider(), host -> {
            lookupCount.incrementAndGet();
            if ("frontend".equalsIgnoreCase(host)) {
                return new InetAddress[]{InetAddress.getByAddress(new byte[]{(byte) 172, 19, 0, 7})};
            }
            throw new UnknownHostException(host);
        });

        // 经受信任 frontend 容器代理的不同客户端独立计数，不会误合并成代理容器 IP
        MockHttpServletRequest clientA = proxyRequest("172.19.0.7", "203.0.113.20");
        MockHttpServletRequest clientB = proxyRequest("172.19.0.7", "203.0.113.21");
        assertEquals("203.0.113.20", limiter.resolveClientIp(clientA));
        assertEquals("203.0.113.21", limiter.resolveClientIp(clientB));
        assertTrue(limiter.checkBeforeLogin(clientA, "a1").allowed());
        assertFalse(limiter.checkBeforeLogin(clientA, "a2").allowed());
        assertTrue(limiter.checkBeforeLogin(clientB, "b1").allowed());

        // 同网段非 frontend 容器（如 Docker 网关 172.19.0.1）直连伪造头仍被拒绝采信
        MockHttpServletRequest directGateway = proxyRequest("172.19.0.1", "203.0.113.99");
        assertEquals("172.19.0.1", limiter.resolveClientIp(directGateway));
        assertEquals(1, lookupCount.get());
    }

    @Test
    void ignoresMalformedForwardedHeaderValuesWithoutDnsLookup() {
        LoginRateLimitProperties props = new LoginRateLimitProperties();
        props.setTrustForwardedFor(true);
        props.setTrustedProxies(List.of("172.19.0.7"));
        LoginRateLimiter limiter = new LoginRateLimiter(props, emptyProvider(), host -> {
            fail("绝不应把不可信请求头当作主机名解析: " + host);
            return new InetAddress[0];
        });

        MockHttpServletRequest malformed = new MockHttpServletRequest();
        malformed.setRemoteAddr("172.19.0.7");
        malformed.addHeader("X-Forwarded-For", "evil.example.com, ::::, 999.1.2.3");
        malformed.addHeader("X-Real-IP", "not-an-ip");
        assertEquals("172.19.0.7", limiter.resolveClientIp(malformed));

        MockHttpServletRequest validIpv6 = new MockHttpServletRequest();
        validIpv6.setRemoteAddr("172.19.0.7");
        validIpv6.addHeader("X-Forwarded-For", "2001:db8::10, invalid-token");
        assertEquals("2001:db8:0:0:0:0:0:10", limiter.resolveClientIp(validIpv6));
    }

    @Test
    void usesRedisWhenAvailableAndFallsBackCleanlyOnRedisFailure() {
        LoginRateLimitProperties props = new LoginRateLimitProperties();
        props.setMaxAttemptsPerIp(2);
        props.setIpWindowSeconds(60);
        props.setMaxFailuresPerAccount(5);

        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment(startsWith("fmp:auth:login:ip:"))).thenReturn(1L, 3L);
        when(redis.getExpire(startsWith("fmp:auth:login:ip:"), eq(TimeUnit.SECONDS))).thenReturn(55L);
        when(ops.get(startsWith("fmp:auth:login:acctfail:"))).thenReturn(null);

        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);

        LoginRateLimiter limiter = new LoginRateLimiter(props, provider);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.0.8");

        assertTrue(limiter.checkBeforeLogin(req, "u1").allowed());
        verify(redis).expire(startsWith("fmp:auth:login:ip:"), eq(Duration.ofSeconds(60)));
        LoginRateLimiter.Decision blocked = limiter.checkBeforeLogin(req, "u1");
        assertFalse(blocked.allowed());
        assertEquals(55L, blocked.retryAfterSeconds());

        // Redis 异常时降级为本地计数器而非抛 500
        when(ops.increment(anyString())).thenThrow(new RuntimeException("redis down"));
        MockHttpServletRequest fallbackReq = new MockHttpServletRequest();
        fallbackReq.setRemoteAddr("10.0.0.9");
        assertTrue(limiter.checkBeforeLogin(fallbackReq, "u2").allowed());
        assertTrue(limiter.checkBeforeLogin(fallbackReq, "u2").allowed());
        assertFalse(limiter.checkBeforeLogin(fallbackReq, "u2").allowed());
    }

    @Test
    void nginxProxyOverwritesClientForwardedForHeader() throws Exception {
        Path nginxConf = Path.of("..", "frontend", "nginx.conf").normalize();
        if (!Files.exists(nginxConf)) {
            nginxConf = Path.of("frontend", "nginx.conf").normalize();
        }
        assertTrue(Files.exists(nginxConf), "应能定位 frontend/nginx.conf");
        String content = Files.readString(nginxConf);
        assertFalse(content.contains("$proxy_add_x_forwarded_for"),
                "唯一边界反代禁止使用 $proxy_add_x_forwarded_for 保留客户端伪造 X-Forwarded-For");
        assertTrue(content.contains("proxy_set_header X-Forwarded-For $remote_addr;"),
                "边界反代应使用 $remote_addr 覆写 X-Forwarded-For");
    }

    private static MockHttpServletRequest proxyRequest(String remoteAddr, String xff) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr(remoteAddr);
        req.addHeader("X-Forwarded-For", xff);
        return req;
    }

    @SuppressWarnings("unchecked")
    private ObjectProvider<StringRedisTemplate> emptyProvider() {
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        return provider;
    }
}
