package com.zcx.domain.dto.organization;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 平台管理员创建主办组织最小闭环请求，须指定有效 ORGANIZER_ADMIN 账号。 */
public record CreateOrganizerRequest(
        @NotBlank(message = "组织名称不能为空。")
        @Size(min = 1, max = 200, message = "组织名称长度须在 1 到 200 字以内。")
        String displayName,
        @NotBlank(message = "组织管理员账户引用不能为空。")
        @Pattern(regexp = "^acct_[0-9a-f]{32}$", message = "adminAccountRef 格式无效。")
        String adminAccountRef) {
}
