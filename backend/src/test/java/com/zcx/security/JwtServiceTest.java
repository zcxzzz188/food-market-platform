package com.zcx.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.ref.ExternalRefGenerator;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    @Test
    void issuesAndVerifiesRs256AccessAndRefreshTokensWithKid() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        JwtProperties properties = new JwtProperties();
        properties.setIssuer("test-issuer");
        properties.setAudience("test-audience");
        properties.setKeyId("test-kid");
        JwtService service = new JwtService(new ObjectMapper(), properties, new ExternalRefGenerator(),
                keyPair.getPrivate(), keyPair.getPublic());

        Instant now = Instant.now();
        JwtService.IssuedToken access = service.issueAccess("acct_0123456789abcdef0123456789abcdef",
                "fam_0123456789abcdef0123456789abcdef", now);
        JwtService.AccessClaims accessClaims = service.validateAccess(access.value(), now.plusSeconds(1));
        assertEquals("acct_0123456789abcdef0123456789abcdef", accessClaims.accountRef());
        assertEquals("fam_0123456789abcdef0123456789abcdef", accessClaims.familyRef());
        assertTrue(access.value().split("\\.")[0].length() > 0);

        JwtService.IssuedToken refresh = service.issueRefresh("acct_0123456789abcdef0123456789abcdef",
                "fam_0123456789abcdef0123456789abcdef", now, now.plusSeconds(604800));
        assertEquals("acct_0123456789abcdef0123456789abcdef",
                service.validateRefresh(refresh.value(), now.plusSeconds(1)).accountRef());
        String[] parts = refresh.value().split("\\.", -1);
        byte[] signature = Base64.getUrlDecoder().decode(parts[2]);
        signature[0] ^= 1;
        String tampered = parts[0] + "." + parts[1] + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
        assertThrows(JwtService.JwtValidationException.class,
                () -> service.validateRefresh(tampered, now.plusSeconds(1)));
    }
}
