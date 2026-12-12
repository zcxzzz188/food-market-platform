package com.zcx.domain.dto.organization;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** 被邀请方凭一次性邀请码接受组织邀请请求。 */
public record AcceptOrganizerInvitationRequest(
        @NotBlank(message = "邀请码不能为空。")
        @Pattern(regexp = "^invc_[0-9a-f]{32}$", message = "邀请码格式无效。")
        String inviteCode,
        @Pattern(regexp = "^inv_[0-9a-f]{32}$", message = "invitationRef 格式无效。")
        String invitationRef) {
}
