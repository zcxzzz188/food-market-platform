package com.zcx.security;

import com.zcx.common.exception.ApiExceptions;
import java.nio.charset.StandardCharsets;

/**
 * 统一强口令校验器（用于本人改密与受控开户初始口令；不回显口令原文）。
 * 规则：至少 8 个字符、按 UTF-8 编码不超过 72 字节（与 BCrypt 输入上限一致）、不含空白或控制字符、
 * 至少包含大写字母/小写字母/数字/特殊字符中的 3 类，且不得与登录标识相同。
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_UTF8_BYTES = 72;

    private PasswordPolicy() {
    }

    public static boolean exceedsMaxBytes(String rawPassword) {
        return rawPassword != null && utf8ByteLength(rawPassword) > MAX_UTF8_BYTES;
    }

    public static int utf8ByteLength(String rawPassword) {
        return rawPassword == null ? 0 : rawPassword.getBytes(StandardCharsets.UTF_8).length;
    }

    public static void validateNewPassword(String rawPassword, String loginIdentifier) {
        if (rawPassword == null || rawPassword.length() < MIN_LENGTH) {
            throw ApiExceptions.validation("新密码长度至少为 8 个字符，且按 UTF-8 编码不超过 72 字节。");
        }
        if (utf8ByteLength(rawPassword) > MAX_UTF8_BYTES) {
            throw ApiExceptions.validation("新密码按 UTF-8 编码不能超过 72 字节。");
        }
        boolean hasUpper = false;
        boolean hasLower = false;
        boolean hasDigit = false;
        boolean hasSpecial = false;
        for (int i = 0; i < rawPassword.length(); i++) {
            char ch = rawPassword.charAt(i);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)) {
                throw ApiExceptions.validation("新密码不能包含空白或控制字符。");
            }
            if (ch >= 'A' && ch <= 'Z') {
                hasUpper = true;
            } else if (ch >= 'a' && ch <= 'z') {
                hasLower = true;
            } else if (ch >= '0' && ch <= '9') {
                hasDigit = true;
            } else {
                hasSpecial = true;
            }
        }
        int categories = (hasUpper ? 1 : 0) + (hasLower ? 1 : 0) + (hasDigit ? 1 : 0) + (hasSpecial ? 1 : 0);
        if (categories < 3) {
            throw ApiExceptions.validation("新密码须至少包含大写字母、小写字母、数字和特殊字符中的三类。");
        }
        if (loginIdentifier != null && !loginIdentifier.isBlank()
                && rawPassword.equalsIgnoreCase(loginIdentifier.trim())) {
            throw ApiExceptions.validation("新密码不能与登录标识相同。");
        }
    }
}
