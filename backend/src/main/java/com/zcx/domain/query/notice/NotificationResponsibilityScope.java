package com.zcx.domain.query.notice;

/** 从业务来源解析的治理范围，不替换通知的收件可见范围。 */
public record NotificationResponsibilityScope(Long organizerId, Long marketId, Long merchantAccountId) { }
