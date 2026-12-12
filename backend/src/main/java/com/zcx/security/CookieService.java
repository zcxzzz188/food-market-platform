package com.zcx.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Objects;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/** 按生产/local合同写入和清除 Refresh/CSRF Cookie。 */
@Component
public class CookieService {

    private static final Duration REFRESH_MAX_AGE = Duration.ofDays(7);

    private final CookieProperties properties;

    public CookieService(CookieProperties properties) {
        this.properties = properties;
    }

    public void write(HttpServletRequest request,
                      HttpServletResponse response,
                      String refreshToken,
                      String csrfToken) {
        boolean secure = isSecure(request);
        String refreshPath = properties.getPath();
        String csrfPath = csrfPath();
        response.addHeader("Set-Cookie", cookie("refresh_token", refreshToken, true, secure, refreshPath, REFRESH_MAX_AGE));
        response.addHeader("Set-Cookie", cookie("csrf_token", csrfToken, false, secure, csrfPath, REFRESH_MAX_AGE));
        if (!Objects.equals(csrfPath, refreshPath)) {
            response.addHeader("Set-Cookie", cookie("csrf_token", "", false, secure, refreshPath, Duration.ZERO));
        }
    }

    public void clear(HttpServletRequest request, HttpServletResponse response) {
        boolean secure = isSecure(request);
        String refreshPath = properties.getPath();
        String csrfPath = csrfPath();
        response.addHeader("Set-Cookie", cookie("refresh_token", "", true, secure, refreshPath, Duration.ZERO));
        response.addHeader("Set-Cookie", cookie("csrf_token", "", false, secure, csrfPath, Duration.ZERO));
        if (!Objects.equals(csrfPath, refreshPath)) {
            response.addHeader("Set-Cookie", cookie("csrf_token", "", false, secure, refreshPath, Duration.ZERO));
        }
    }

    private boolean isSecure(HttpServletRequest request) {
        boolean secure = properties.isSecure();
        if (properties.isLocalProfile() && "localhost".equalsIgnoreCase(request.getServerName())) {
            secure = false;
        }
        return secure;
    }

    private String csrfPath() {
        String path = properties.getCsrfPath();
        return path == null || path.isBlank() ? "/" : path;
    }

    private String cookie(String name, String value, boolean httpOnly, boolean secure, String path, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(httpOnly)
                .secure(secure)
                .sameSite("Strict")
                .path(path)
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
