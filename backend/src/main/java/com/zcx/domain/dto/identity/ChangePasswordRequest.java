package com.zcx.domain.dto.identity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 本人修改密码请求；可选携带 accountRef 时必须与当前认证主体一致，严禁代改他人密码。 */
public record ChangePasswordRequest(
        @Pattern(regexp = "^acct_[0-9a-f]{32}$", message = "accountRef 格式无效。")
        String accountRef,
        @NotBlank(message = "当前密码不能为空。")
        @Size(max = 256, message = "当前密码长度超限。")
        String currentPassword,
        @NotBlank(message = "新密码不能为空。")
        String newPassword) {
}
