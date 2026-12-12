package com.zcx.security;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertTrue;

class CookieServiceTest {

    @Test
    void localProfileOnlyDisablesSecureForLocalhostAndSeparatesCsrfPath() {
        CookieProperties properties = new CookieProperties();
        properties.setLocalProfile(true);
        properties.setSecure(true);
        CookieService service = new CookieService(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServerName("localhost");
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.write(request, response, "refresh-value", "csrf-value");

        List<String> headers = response.getHeaders("Set-Cookie");
        assertTrue(headers.stream()
                .allMatch(cookie -> cookie.contains("SameSite=Strict") && !cookie.contains("Secure")));
        assertTrue(headers.stream()
                .anyMatch(cookie -> cookie.contains("refresh_token=refresh-value")
                        && cookie.contains("HttpOnly")
                        && cookie.contains("Path=/api/v1/auth")));
        assertTrue(headers.stream()
                .anyMatch(cookie -> cookie.contains("csrf_token=csrf-value")
                        && !cookie.contains("HttpOnly")
                        && cookie.contains("Path=/")
                        && !cookie.contains("Path=/api/v1/auth")));
        assertTrue(headers.stream()
                .anyMatch(cookie -> cookie.startsWith("csrf_token=;")
                        && cookie.contains("Path=/api/v1/auth")
                        && cookie.contains("Max-Age=0")));
    }

    @Test
    void clearExpiresRefreshAndCsrfCookiesAcrossConfiguredPaths() {
        CookieProperties properties = new CookieProperties();
        properties.setLocalProfile(true);
        properties.setSecure(true);
        CookieService service = new CookieService(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServerName("example.test");
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.clear(request, response);

        List<String> headers = response.getHeaders("Set-Cookie");
        assertTrue(headers.stream().allMatch(cookie -> cookie.contains("Secure") && cookie.contains("Max-Age=0")));
        assertTrue(headers.stream()
                .anyMatch(cookie -> cookie.startsWith("refresh_token=;")
                        && cookie.contains("HttpOnly")
                        && cookie.contains("Path=/api/v1/auth")));
        assertTrue(headers.stream()
                .anyMatch(cookie -> cookie.startsWith("csrf_token=;")
                        && !cookie.contains("HttpOnly")
                        && cookie.contains("Path=/")
                        && !cookie.contains("Path=/api/v1/auth")));
        assertTrue(headers.stream()
                .anyMatch(cookie -> cookie.startsWith("csrf_token=;")
                        && cookie.contains("Path=/api/v1/auth")));
    }

    @Test
    void productionCookieRemainsSecure() {
        CookieProperties properties = new CookieProperties();
        properties.setLocalProfile(true);
        properties.setSecure(true);
        CookieService service = new CookieService(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServerName("example.test");
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.write(request, response, "refresh-value", "csrf-value");
        assertTrue(response.getHeaders("Set-Cookie").stream().allMatch(cookie -> cookie.contains("Secure")));
    }
}
