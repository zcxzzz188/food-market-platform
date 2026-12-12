package com.zcx.domain.dto.notice;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** P-05 通知确认、责任人失败跟进与联系邮箱配置请求。 */
public final class NoticeRequests {

    private NoticeRequests() {
    }

    public record Confirm(@Size(max = 500) String confirmNote) {
    }

    public record Followup(
            @NotBlank @Pattern(regexp = "MANUAL_CONTACT|TASK_CARD_FORWARDED") String channelCode,
            @NotBlank @Size(max = 500) String followupNote) {
    }

    public record ContactSettings(
            @Size(max = 255) String contactEmail,
            @NotNull Boolean emailNotificationEnabled) {
    }
}
