package com.zcx.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsrfTokenServiceTest {

    @Test
    void bindsSignedDoubleSubmitTokenToTheRefreshFamily() {
        JwtProperties properties = new JwtProperties();
        properties.setCsrfSecret("01234567890123456789012345678901");
        CsrfTokenService service = new CsrfTokenService(properties);
        String token = service.issue("fam_0123456789abcdef0123456789abcdef");
        assertTrue(service.matches(token, token, "fam_0123456789abcdef0123456789abcdef"));
        assertFalse(service.matches(token, token, "fam_abcdef0123456789abcdef0123456789"));
        assertFalse(service.matches(token, token + "x", "fam_0123456789abcdef0123456789abcdef"));
    }
}
