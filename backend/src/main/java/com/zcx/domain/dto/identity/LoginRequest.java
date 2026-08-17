package com.zcx.domain.dto.identity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 登录请求；不接受客户端角色、组织、活动或租户声明。 */
public record LoginRequest(
        @NotBlank @Size(max = 255) String loginIdentifier,
        @NotBlank @Size(max = 256) String password) {
}
