package com.zcx.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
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
        boolean secure = properties.isSecure();
        if (properties.isLocalProfile() && "localhost".equalsIgnoreCase(request.getServerName())) {
            secure = false;
        }
        response.addHeader("Set-Cookie", cookie("refresh_token", refreshToken, true, secure, REFRESH_MAX_AGE));
        response.addHeader("Set-Cookie", cookie("csrf_token", csrfToken, false, secure, REFRESH_MAX_AGE));
    }

    public void clear(HttpServletRequest request, HttpServletResponse response) {
        boolean secure = properties.isSecure();
        if (properties.isLocalProfile() && "localhost".equalsIgnoreCase(request.getServerName())) {
            secure = false;
        }
        response.addHeader("Set-Cookie", cookie("refresh_token", "", true, secure, Duration.ZERO));
        response.addHeader("Set-Cookie", cookie("csrf_token", "", false, secure, Duration.ZERO));
    }

    private String cookie(String name, String value, boolean httpOnly, boolean secure, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(httpOnly)
                .secure(secure)
                .sameSite("Strict")
                .path(properties.getPath())
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
