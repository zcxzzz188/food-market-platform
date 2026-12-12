package com.zcx.security;

import com.zcx.common.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordPolicyTest {

    @Test
    void acceptsStrongPasswordWithAtLeastThreeCharacterCategories() {
        assertDoesNotThrow(() -> PasswordPolicy.validateNewPassword("Abcd1234", "staff01"));
        assertDoesNotThrow(() -> PasswordPolicy.validateNewPassword("Market#2026!", "staff01"));
    }

    @Test
    void enforces72Utf8ByteLimitForAsciiAndMultibytePasswords() {
        String ascii72 = "Aa1!" + "b".repeat(68);
        assertEquals(72, ascii72.getBytes(StandardCharsets.UTF_8).length);
        assertDoesNotThrow(() -> PasswordPolicy.validateNewPassword(ascii72, "staff01"));

        String ascii73 = "Aa1!" + "b".repeat(69);
        assertEquals(73, ascii73.getBytes(StandardCharsets.UTF_8).length);
        BusinessException ex73 = assertThrows(BusinessException.class,
                () -> PasswordPolicy.validateNewPassword(ascii73, "staff01"));
        assertEquals("VALIDATION_FAILED", ex73.getErrorCode().name());
        assertTrue(ex73.getMessage().contains("72 字节"));

        String ascii80 = "Aa1!" + "b".repeat(76);
        assertEquals(80, ascii80.getBytes(StandardCharsets.UTF_8).length);
        BusinessException ex80 = assertThrows(BusinessException.class,
                () -> PasswordPolicy.validateNewPassword(ascii80, "staff01"));
        assertEquals("VALIDATION_FAILED", ex80.getErrorCode().name());
        assertTrue(ex80.getMessage().contains("72 字节"));

        // 多字节 UTF-8：每个中文占 3 字节；4 + 22*3 + 2 = 72 字节（28 字符）应通过
        String multibyte72 = "Aa1!" + "食".repeat(22) + "xy";
        assertEquals(28, multibyte72.length());
        assertEquals(72, multibyte72.getBytes(StandardCharsets.UTF_8).length);
        assertDoesNotThrow(() -> PasswordPolicy.validateNewPassword(multibyte72, "staff01"));

        // 多字节 UTF-8：4 + 23*3 = 73 字节（仅 27 字符，但超过 72 字节）应被拒
        String multibyte73 = "Aa1!" + "食".repeat(23);
        assertEquals(27, multibyte73.length());
        assertEquals(73, multibyte73.getBytes(StandardCharsets.UTF_8).length);
        BusinessException exMulti73 = assertThrows(BusinessException.class,
                () -> PasswordPolicy.validateNewPassword(multibyte73, "staff01"));
        assertEquals("VALIDATION_FAILED", exMulti73.getErrorCode().name());
        assertTrue(exMulti73.getMessage().contains("72 字节"));
    }

    @Test
    void rejectsWeakWhitespaceOrLoginMatchingPasswords() {
        BusinessException tooShort = assertThrows(BusinessException.class,
                () -> PasswordPolicy.validateNewPassword("Ab1!567", "staff01"));
        assertEquals("VALIDATION_FAILED", tooShort.getErrorCode().name());

        BusinessException lowComplexity = assertThrows(BusinessException.class,
                () -> PasswordPolicy.validateNewPassword("abcdefgh12", "staff01"));
        assertEquals("VALIDATION_FAILED", lowComplexity.getErrorCode().name());

        BusinessException hasSpace = assertThrows(BusinessException.class,
                () -> PasswordPolicy.validateNewPassword("Abcd 1234!", "staff01"));
        assertEquals("VALIDATION_FAILED", hasSpace.getErrorCode().name());

        BusinessException sameAsLogin = assertThrows(BusinessException.class,
                () -> PasswordPolicy.validateNewPassword("StaffUser1", "staffuser1"));
        assertEquals("VALIDATION_FAILED", sameAsLogin.getErrorCode().name());
    }
}
