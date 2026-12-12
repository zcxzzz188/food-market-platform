package com.zcx.domain.dto.organization;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 主办方管理员向本组织发起成员邀请请求。 */
public record CreateOrganizerInvitationRequest(
        @NotBlank(message = "目标登录标识不能为空。")
        @Size(min = 1, max = 255, message = "目标登录标识长度超限。")
        String targetLoginIdentifier,
        @Min(value = 1, message = "邀请有效期至少为 1 秒。")
        @Max(value = 604800, message = "邀请有效期最长不超过 7 天（604800 秒）。")
        Long expiresInSeconds) {
}
