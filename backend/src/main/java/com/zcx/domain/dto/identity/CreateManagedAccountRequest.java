package com.zcx.domain.dto.identity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 平台管理员受控开户请求；须显式指定非平台管理员业务角色，初始密码强制满足口令策略且首次登录必改密。 */
public record CreateManagedAccountRequest(
        @NotBlank(message = "登录标识不能为空。")
        @Size(min = 3, max = 64, message = "登录标识长度须为 3 到 64 位。")
        @Pattern(regexp = "^[A-Za-z0-9._@-]{3,64}$", message = "登录标识仅支持字母、数字及 . _ @ -。")
        String loginIdentifier,
        @NotBlank(message = "初始密码不能为空。")
        String initialPassword,
        @NotBlank(message = "角色代码不能为空。")
        @Pattern(regexp = "PLATFORM_CERT_REVIEWER|ORGANIZER_ADMIN|ORGANIZER_STAFF|FOOD_MERCHANT",
                message = "受控开户须显式指定合法业务角色，不得授予平台管理员角色。")
        String roleCode,
        @Pattern(regexp = "^org_[0-9a-f]{32}$", message = "organizerRef 格式无效。")
        String organizerRef) {
}
