package com.zcx.security;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertTrue;

class CookieServiceTest {

    @Test
    void localProfileOnlyDisablesSecureForLocalhost() {
        CookieProperties properties = new CookieProperties();
        properties.setLocalProfile(true);
        properties.setSecure(true);
        CookieService service = new CookieService(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServerName("localhost");
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.write(request, response, "refresh-value", "csrf-value");

        assertTrue(response.getHeaders("Set-Cookie").stream()
                .allMatch(cookie -> cookie.contains("SameSite=Strict") && !cookie.contains("Secure")));
        assertTrue(response.getHeaders("Set-Cookie").stream()
                .anyMatch(cookie -> cookie.contains("refresh_token=refresh-value") && cookie.contains("HttpOnly")));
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
