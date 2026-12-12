package com.zcx.security;

import com.zcx.common.ref.Sha256;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 登录限流器：优先使用已有 Redis 维护跨实例一致的固定窗口计数；
 * 无 Redis 或 Redis 短暂不可达时平滑回退至进程内窗口计数器，既不阻断正常业务也不丧失限流保护。
 */
@Component
public class LoginRateLimiter {

    private static final Logger LOGGER = LoggerFactory.getLogger(LoginRateLimiter.class);
    private static final String IP_KEY_PREFIX = "fmp:auth:login:ip:";
    private static final String ACCOUNT_FAIL_KEY_PREFIX = "fmp:auth:login:acctfail:";
    private static final long HOST_CACHE_TTL_MS = 10_000L;
    private static final long HOST_REFRESH_MIN_INTERVAL_MS = 1_000L;

    private final LoginRateLimitProperties properties;
    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final HostResolver hostResolver;
    private final ConcurrentHashMap<String, LocalWindow> localWindows = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CachedHostAddresses> trustedHostCache = new ConcurrentHashMap<>();

    @Autowired
    public LoginRateLimiter(LoginRateLimitProperties properties,
                            ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this(properties, redisTemplateProvider, InetAddress::getAllByName);
    }

    LoginRateLimiter(LoginRateLimitProperties properties,
                     ObjectProvider<StringRedisTemplate> redisTemplateProvider,
                     HostResolver hostResolver) {
        this.properties = properties;
        this.redisTemplateProvider = redisTemplateProvider;
        this.hostResolver = hostResolver == null ? InetAddress::getAllByName : hostResolver;
    }

    public Decision checkBeforeLogin(HttpServletRequest httpRequest, String loginIdentifier) {
        if (!properties.isEnabled()) {
            return Decision.allow();
        }
        String clientIp = resolveClientIp(httpRequest);
        if (clientIp != null && !clientIp.isBlank() && properties.getMaxAttemptsPerIp() > 0) {
            String ipKey = IP_KEY_PREFIX + Sha256.hex(clientIp);
            WindowState ipState = incrementWindow(ipKey, properties.getIpWindowSeconds());
            if (ipState.count() > properties.getMaxAttemptsPerIp()) {
                return Decision.blocked(Math.max(1L, ipState.ttlSeconds()), "IP_RATE_LIMIT");
            }
        }
        String normalizedAccount = normalizeAccount(loginIdentifier);
        if (normalizedAccount != null && properties.getMaxFailuresPerAccount() > 0) {
            String acctKey = ACCOUNT_FAIL_KEY_PREFIX + Sha256.hex(normalizedAccount);
            WindowState acctState = readWindow(acctKey);
            if (acctState.count() >= properties.getMaxFailuresPerAccount()) {
                return Decision.blocked(Math.max(1L, acctState.ttlSeconds()), "ACCOUNT_FAILURE_LIMIT");
            }
        }
        return Decision.allow();
    }

    public void recordFailure(String loginIdentifier) {
        if (!properties.isEnabled() || properties.getMaxFailuresPerAccount() <= 0) {
            return;
        }
        String normalizedAccount = normalizeAccount(loginIdentifier);
        if (normalizedAccount == null) {
            return;
        }
        incrementWindow(ACCOUNT_FAIL_KEY_PREFIX + Sha256.hex(normalizedAccount),
                properties.getAccountWindowSeconds());
    }

    public void clearFailures(String loginIdentifier) {
        String normalizedAccount = normalizeAccount(loginIdentifier);
        if (normalizedAccount == null) {
            return;
        }
        String key = ACCOUNT_FAIL_KEY_PREFIX + Sha256.hex(normalizedAccount);
        localWindows.remove(key);
        StringRedisTemplate redis = redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable();
        if (redis != null) {
            try {
                redis.delete(key);
            } catch (RuntimeException exception) {
                LOGGER.warn("Redis 清理登录失败计数失败，已清理本地计数: {}", exception.getClass().getSimpleName());
            }
        }
    }

    /**
     * 解析客户端真实来源 IP：
     * 1. 默认严格使用 TCP 真实对端 remoteAddr，完全忽略客户端自带的 X-Forwarded-For / X-Real-IP；
     * 2. 仅当开启 trustForwardedFor 且 remoteAddr 命中 trustedProxies（精确 IP、CIDR 或可信代理主机名）时，
     *    才采信代理转发头，并从右向左剥离可信代理跳数，取最右侧非受信任代理的合法 IP 字面量。
     */
    public String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remoteRaw = request.getRemoteAddr();
        if (remoteRaw == null || remoteRaw.isBlank()) {
            return "unknown";
        }
        InetAddress remoteAddress = parseIpLiteral(remoteRaw);
        if (remoteAddress == null) {
            return remoteRaw.trim();
        }
        String normalizedRemote = remoteAddress.getHostAddress();
        if (!properties.isTrustForwardedFor() || !isTrustedProxy(remoteAddress, true)) {
            return normalizedRemote;
        }

        List<InetAddress> forwardedChain = extractForwardedChain(request);
        for (int i = forwardedChain.size() - 1; i >= 0; i--) {
            InetAddress candidate = forwardedChain.get(i);
            if (!isTrustedProxy(candidate, false)) {
                return candidate.getHostAddress();
            }
        }

        InetAddress realIp = parseIpLiteral(request.getHeader("X-Real-IP"));
        if (realIp != null && !isTrustedProxy(realIp, false)) {
            return realIp.getHostAddress();
        }
        return normalizedRemote;
    }

    private List<InetAddress> extractForwardedChain(HttpServletRequest request) {
        List<InetAddress> chain = new ArrayList<>();
        Enumeration<String> headers = request.getHeaders("X-Forwarded-For");
        if (headers != null && headers.hasMoreElements()) {
            while (headers.hasMoreElements()) {
                appendForwardedHeader(headers.nextElement(), chain);
            }
        } else {
            appendForwardedHeader(request.getHeader("X-Forwarded-For"), chain);
        }
        return chain;
    }

    private static void appendForwardedHeader(String headerValue, List<InetAddress> target) {
        if (headerValue == null || headerValue.isBlank()) {
            return;
        }
        String[] parts = headerValue.split(",");
        for (String part : parts) {
            InetAddress parsed = parseIpLiteral(part);
            if (parsed != null) {
                target.add(parsed);
            }
        }
    }

    private boolean isTrustedProxy(InetAddress candidate, boolean allowHostRefresh) {
        List<String> trustedEntries = properties.getTrustedProxies();
        if (candidate == null || trustedEntries == null || trustedEntries.isEmpty()) {
            return false;
        }
        for (String rawEntry : trustedEntries) {
            if (rawEntry == null || rawEntry.isBlank()) {
                continue;
            }
            String entry = rawEntry.trim();
            int slashIndex = entry.indexOf('/');
            if (slashIndex > 0) {
                if (matchesCidr(candidate, entry.substring(0, slashIndex), entry.substring(slashIndex + 1))) {
                    return true;
                }
                continue;
            }
            InetAddress exactIp = parseIpLiteral(entry);
            if (exactIp != null) {
                if (Arrays.equals(candidate.getAddress(), exactIp.getAddress())) {
                    return true;
                }
                continue;
            }
            if (matchesTrustedHost(candidate, entry, allowHostRefresh)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesTrustedHost(InetAddress candidate, String hostname, boolean allowRefreshOnMiss) {
        String key = hostname.toLowerCase(Locale.ROOT);
        long nowMs = System.currentTimeMillis();
        CachedHostAddresses cached = trustedHostCache.get(key);
        if (cached == null || cached.expiresAtMs <= nowMs) {
            cached = resolveAndCacheHost(key, hostname, nowMs);
        }
        if (containsAddress(cached.addresses, candidate)) {
            return true;
        }
        // 容器重建换 IP 时允许在节流间隔后主动刷新一次，避免误把新代理容器当成直连客户端
        if (allowRefreshOnMiss && (nowMs - cached.resolvedAtMs) >= HOST_REFRESH_MIN_INTERVAL_MS) {
            cached = resolveAndCacheHost(key, hostname, nowMs);
            return containsAddress(cached.addresses, candidate);
        }
        return false;
    }

    private CachedHostAddresses resolveAndCacheHost(String cacheKey, String hostname, long nowMs) {
        try {
            InetAddress[] resolved = hostResolver.resolveAll(hostname);
            List<InetAddress> addresses = resolved == null ? List.of() : List.of(resolved);
            long ttl = addresses.isEmpty() ? HOST_REFRESH_MIN_INTERVAL_MS : HOST_CACHE_TTL_MS;
            CachedHostAddresses entry = new CachedHostAddresses(addresses, nowMs, nowMs + ttl);
            trustedHostCache.put(cacheKey, entry);
            return entry;
        } catch (UnknownHostException | RuntimeException exception) {
            LOGGER.debug("受信任代理主机名 {} 暂不可解析，本次不授予代理信任: {}",
                    hostname, exception.getClass().getSimpleName());
            CachedHostAddresses empty = new CachedHostAddresses(List.of(), nowMs, nowMs + HOST_REFRESH_MIN_INTERVAL_MS);
            trustedHostCache.put(cacheKey, empty);
            return empty;
        }
    }

    private static boolean containsAddress(List<InetAddress> addresses, InetAddress candidate) {
        byte[] targetBytes = candidate.getAddress();
        for (InetAddress address : addresses) {
            if (address != null && Arrays.equals(address.getAddress(), targetBytes)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesCidr(InetAddress candidate, String networkPart, String prefixPart) {
        InetAddress network = parseIpLiteral(networkPart);
        if (network == null) {
            return false;
        }
        byte[] candidateBytes = candidate.getAddress();
        byte[] networkBytes = network.getAddress();
        if (candidateBytes.length != networkBytes.length) {
            return false;
        }
        int prefixLength;
        try {
            prefixLength = Integer.parseInt(prefixPart.trim());
        } catch (NumberFormatException exception) {
            return false;
        }
        int maxBits = networkBytes.length * 8;
        if (prefixLength < 0 || prefixLength > maxBits) {
            return false;
        }
        int fullBytes = prefixLength / 8;
        int remainingBits = prefixLength % 8;
        for (int i = 0; i < fullBytes; i++) {
            if (candidateBytes[i] != networkBytes[i]) {
                return false;
            }
        }
        if (remainingBits > 0) {
            int mask = 0xFF << (8 - remainingBits);
            return (candidateBytes[fullBytes] & mask) == (networkBytes[fullBytes] & mask);
        }
        return true;
    }

    /**
     * 仅解析纯 IPv4/IPv6 字面量，严禁对不可信请求头触发 DNS 解析。
     */
    static InetAddress parseIpLiteral(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            text = text.substring(1, text.length() - 1).trim();
        }
        if (text.length() >= 2 && text.startsWith("[") && text.endsWith("]")) {
            text = text.substring(1, text.length() - 1).trim();
        }
        int zoneIdx = text.indexOf('%');
        if (zoneIdx > 0) {
            text = text.substring(0, zoneIdx);
        }
        if (text.isEmpty() || text.length() > 45) {
            return null;
        }
        if (text.indexOf(':') >= 0) {
            return parseIpv6Literal(text);
        }
        return parseIpv4Literal(text);
    }

    private static InetAddress parseIpv4Literal(String text) {
        String[] parts = text.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3) {
                return null;
            }
            if (part.length() > 1 && part.charAt(0) == '0') {
                return null;
            }
            int value = 0;
            for (int j = 0; j < part.length(); j++) {
                char ch = part.charAt(j);
                if (ch < '0' || ch > '9') {
                    return null;
                }
                value = value * 10 + (ch - '0');
            }
            if (value > 255) {
                return null;
            }
            bytes[i] = (byte) value;
        }
        try {
            return InetAddress.getByAddress(bytes);
        } catch (UnknownHostException exception) {
            return null;
        }
    }

    private static InetAddress parseIpv6Literal(String text) {
        int doubleColon = text.indexOf("::");
        if (doubleColon >= 0 && text.indexOf("::", doubleColon + 2) >= 0) {
            return null;
        }
        String leftPart = doubleColon >= 0 ? text.substring(0, doubleColon) : text;
        String rightPart = doubleColon >= 0 ? text.substring(doubleColon + 2) : "";

        List<Integer> leftGroups = parseIpv6Groups(leftPart, doubleColon < 0);
        List<Integer> rightGroups = parseIpv6Groups(rightPart, true);
        if (leftGroups == null || rightGroups == null) {
            return null;
        }
        if (doubleColon < 0) {
            if (leftGroups.size() != 8) {
                return null;
            }
        } else if (leftGroups.size() + rightGroups.size() >= 8) {
            return null;
        }

        byte[] bytes = new byte[16];
        int offset = 0;
        for (int group : leftGroups) {
            bytes[offset++] = (byte) ((group >>> 8) & 0xFF);
            bytes[offset++] = (byte) (group & 0xFF);
        }
        int missingGroups = 8 - leftGroups.size() - rightGroups.size();
        offset += missingGroups * 2;
        for (int group : rightGroups) {
            bytes[offset++] = (byte) ((group >>> 8) & 0xFF);
            bytes[offset++] = (byte) (group & 0xFF);
        }

        // 将 ::ffff:a.b.c.d 归一化为 4 字节 IPv4，确保双栈环境下与 IPv4 白名单一致匹配
        if (isIpv4MappedIpv6(bytes)) {
            byte[] ipv4 = Arrays.copyOfRange(bytes, 12, 16);
            try {
                return InetAddress.getByAddress(ipv4);
            } catch (UnknownHostException exception) {
                return null;
            }
        }
        try {
            return InetAddress.getByAddress(bytes);
        } catch (UnknownHostException exception) {
            return null;
        }
    }

    private static List<Integer> parseIpv6Groups(String segment, boolean allowTrailingIpv4) {
        if (segment.isEmpty()) {
            return List.of();
        }
        String[] tokens = segment.split(":", -1);
        List<Integer> groups = new ArrayList<>(tokens.length + 1);
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (token.isEmpty()) {
                return null;
            }
            if (token.indexOf('.') >= 0) {
                if (!allowTrailingIpv4 || i != tokens.length - 1) {
                    return null;
                }
                InetAddress ipv4 = parseIpv4Literal(token);
                if (ipv4 == null) {
                    return null;
                }
                byte[] v4 = ipv4.getAddress();
                groups.add(((v4[0] & 0xFF) << 8) | (v4[1] & 0xFF));
                groups.add(((v4[2] & 0xFF) << 8) | (v4[3] & 0xFF));
                continue;
            }
            if (token.length() > 4) {
                return null;
            }
            int value = 0;
            for (int j = 0; j < token.length(); j++) {
                int hex = Character.digit(token.charAt(j), 16);
                if (hex < 0) {
                    return null;
                }
                value = (value << 4) | hex;
            }
            groups.add(value);
        }
        return groups;
    }

    private static boolean isIpv4MappedIpv6(byte[] bytes) {
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) {
                return false;
            }
        }
        return (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF;
    }

    @FunctionalInterface
    interface HostResolver {
        InetAddress[] resolveAll(String hostname) throws UnknownHostException;
    }

    private record CachedHostAddresses(List<InetAddress> addresses, long resolvedAtMs, long expiresAtMs) {
    }

    private WindowState incrementWindow(String key, long windowSeconds) {
        long safeWindow = Math.max(1L, windowSeconds);
        StringRedisTemplate redis = redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable();
        if (redis != null) {
            try {
                Long count = redis.opsForValue().increment(key);
                if (count != null && count == 1L) {
                    redis.expire(key, Duration.ofSeconds(safeWindow));
                }
                Long ttl = redis.getExpire(key, TimeUnit.SECONDS);
                if (ttl == null || ttl < 0) {
                    redis.expire(key, Duration.ofSeconds(safeWindow));
                    ttl = safeWindow;
                }
                return new WindowState(count == null ? 1L : count, Math.max(1L, ttl));
            } catch (RuntimeException exception) {
                LOGGER.warn("Redis 登录限流不可用，降级为本地内存窗口限流: {}", exception.getClass().getSimpleName());
            }
        }
        return incrementLocal(key, safeWindow);
    }

    private WindowState readWindow(String key) {
        StringRedisTemplate redis = redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable();
        if (redis != null) {
            try {
                String raw = redis.opsForValue().get(key);
                if (raw == null || raw.isBlank()) {
                    return new WindowState(0L, 0L);
                }
                long count = Long.parseLong(raw.trim());
                Long ttl = redis.getExpire(key, TimeUnit.SECONDS);
                long remain = (ttl == null || ttl < 1L) ? properties.getAccountWindowSeconds() : ttl;
                return new WindowState(count, remain);
            } catch (RuntimeException exception) {
                LOGGER.warn("Redis 读取登录失败计数失败，降级为本地内存计数: {}", exception.getClass().getSimpleName());
            }
        }
        return readLocal(key);
    }

    private WindowState incrementLocal(String key, long windowSeconds) {
        long nowSec = Instant.now().getEpochSecond();
        LocalWindow state = localWindows.compute(key, (k, existing) -> {
            if (existing == null || existing.expiresAtEpochSec <= nowSec) {
                return new LocalWindow(new AtomicLong(1L), nowSec + windowSeconds);
            }
            existing.counter.incrementAndGet();
            return existing;
        });
        long remain = Math.max(1L, state.expiresAtEpochSec - nowSec);
        return new WindowState(state.counter.get(), remain);
    }

    private WindowState readLocal(String key) {
        long nowSec = Instant.now().getEpochSecond();
        LocalWindow existing = localWindows.get(key);
        if (existing == null || existing.expiresAtEpochSec <= nowSec) {
            localWindows.remove(key);
            return new WindowState(0L, 0L);
        }
        return new WindowState(existing.counter.get(), Math.max(1L, existing.expiresAtEpochSec - nowSec));
    }

    private static String normalizeAccount(String loginIdentifier) {
        if (loginIdentifier == null) {
            return null;
        }
        String trimmed = loginIdentifier.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record WindowState(long count, long ttlSeconds) {
    }

    private record LocalWindow(AtomicLong counter, long expiresAtEpochSec) {
    }

    public record Decision(boolean allowed, long retryAfterSeconds, String reason) {
        public static Decision allow() {
            return new Decision(true, 0L, null);
        }

        public static Decision blocked(long retryAfterSeconds, String reason) {
            return new Decision(false, Math.max(1L, retryAfterSeconds), reason);
        }
    }
}
