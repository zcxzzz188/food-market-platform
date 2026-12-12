package com.zcx.common.exception;

import org.springframework.http.HttpStatus;

/** 稳定的六位错误码注册表；前三位必须与 HTTP 状态一致。 */
public enum ErrorCode {
    VALIDATION_FAILED(400001, HttpStatus.BAD_REQUEST, "请求参数无效。"),
    INVALID_QUERY(400002, HttpStatus.BAD_REQUEST, "查询参数无效。"),

    UNAUTHENTICATED(401001, HttpStatus.UNAUTHORIZED, "身份验证失败。"),
    AUTHENTICATION_FAILED(401002, HttpStatus.UNAUTHORIZED, "认证失败。"),
    REFRESH_REJECTED(401003, HttpStatus.UNAUTHORIZED, "刷新凭据不可用。"),

    FORBIDDEN(403001, HttpStatus.FORBIDDEN, "无权执行该操作。"),
    SCOPE_DENIED(403002, HttpStatus.FORBIDDEN, "无权访问该业务范围。"),
    CSRF_REJECTED(403003, HttpStatus.FORBIDDEN, "请求校验失败。"),

    FORBIDDEN_OR_NOT_FOUND(404001, HttpStatus.NOT_FOUND, "目标不可访问。"),
    NOT_FOUND_OR_NOT_PUBLIC(404002, HttpStatus.NOT_FOUND, "目标不存在或未公开。"),

    CONCURRENCY_CONFLICT(409001, HttpStatus.CONFLICT, "数据已变化，请重新读取后重试。"),
    IDEMPOTENCY_KEY_CONFLICT(409002, HttpStatus.CONFLICT, "幂等键已用于不同请求。"),
    CONFLICT(409003, HttpStatus.CONFLICT, "操作冲突，请重新读取后重试。"),
    CONTEXT_UNAVAILABLE(409004, HttpStatus.CONFLICT, "当前身份范围不可用。"),
    CERTIFICATION_CASE_ALREADY_IN_REVIEW(409005, HttpStatus.CONFLICT, "认证案件已进入审核。"),
    MATERIAL_VERSION_CONFLICT(409006, HttpStatus.CONFLICT, "材料版本冲突。"),

    REVIEWER_NOT_AUTHORIZED(422001, HttpStatus.UNPROCESSABLE_ENTITY, "被指定人员不满足当前责任条件。"),
    ACTIVITY_NOT_ELIGIBLE(422002, HttpStatus.UNPROCESSABLE_ENTITY, "当前市集不满足操作条件。"),
    REVIEWER_NOT_CURRENT(422003, HttpStatus.UNPROCESSABLE_ENTITY, "当前审核责任人已失效。"),
    CERTIFICATION_CASE_NOT_DECIDABLE(422004, HttpStatus.UNPROCESSABLE_ENTITY, "认证案件当前不可形成结论。"),
    CERTIFICATION_CORRECTION_NOT_ALLOWED(422005, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许补正提交。"),
    CERTIFICATION_FIRST_SUBMISSION_NOT_ALLOWED(422006, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许首次提交。"),
    CERTIFICATION_NORMAL_UPDATE_NOT_ALLOWED(422007, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许正常更新。"),
    CERTIFICATION_NOT_VALID_FOR_INVALIDATION(422008, HttpStatus.UNPROCESSABLE_ENTITY, "当前认证效力不可失效。"),
    CERTIFICATION_REAUTHENTICATION_NOT_ALLOWED(422009, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许重新认证。"),
    MARKET_APPLICATION_OPEN_NOT_ALLOWED(422010, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许开放申请。"),
    MARKET_APPLICATION_STOP_NOT_ALLOWED(422011, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许停止申请。"),
    MARKET_CANCEL_NOT_ALLOWED(422012, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许取消市集。"),
    MARKET_CONFIGURATION_NOT_EDITABLE(422013, HttpStatus.UNPROCESSABLE_ENTITY, "当前市集配置不可编辑。"),
    MARKET_FACT_END_NOT_ALLOWED(422014, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许形成事实结束。"),
    MARKET_PUBLICATION_NOT_ALLOWED(422015, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许变更公开状态。"),
    MARKET_READY_TO_START_NOT_ALLOWED(422016, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许标记待开始。"),
    MARKET_START_NOT_ALLOWED(422017, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许形成事实开始。"),
    MARKET_TERMINATE_NOT_ALLOWED(422018, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许终止市集。"),
    MARKET_WITHDRAW_NOT_ALLOWED(422019, HttpStatus.UNPROCESSABLE_ENTITY, "当前不允许撤回市集。"),
    ORGANIZER_CERTIFICATION_NOT_APPROVED(422020, HttpStatus.UNPROCESSABLE_ENTITY, "主办组织认证未通过。"),
    MATERIAL_REQUIRED(422021, HttpStatus.UNPROCESSABLE_ENTITY, "缺少当前认证所需材料。"),
    SUBJECT_CERT_NOT_EFFECTIVE(422022, HttpStatus.UNPROCESSABLE_ENTITY, "主体认证当前不可用于资质认证。"),
    MATERIAL_INAPPLICABLE(422023, HttpStatus.UNPROCESSABLE_ENTITY, "当前材料不适用于该商户认证类型。"),
    INPUT_NOT_ALLOWED(422024, HttpStatus.UNPROCESSABLE_ENTITY, "当前输入不允许用于该认证任务。"),
    RESPONSIBILITY_DENIED(422025, HttpStatus.UNPROCESSABLE_ENTITY, "当前账号不具备该认证责任范围。"),
    SUMMARY_NOT_AVAILABLE(422026, HttpStatus.UNPROCESSABLE_ENTITY, "认证摘要当前不可提供。"),
    AI_CORRECTION_NOT_ALLOWED(422027, HttpStatus.UNPROCESSABLE_ENTITY, "当前 AI 结果不允许人工修正。"),
    REGISTRATION_NOT_COMPLETED(422028, HttpStatus.UNPROCESSABLE_ENTITY, "商户注册尚未完成。"),
    FILE_PURPOSE_DENIED(422029, HttpStatus.UNPROCESSABLE_ENTITY, "当前业务用途不允许上传。"),
    FILE_VALIDATION_FAILED(422030, HttpStatus.UNPROCESSABLE_ENTITY, "文件对象完整性校验失败。"),
    ADMISSION_NOT_ALLOWED(422031, HttpStatus.UNPROCESSABLE_ENTITY, "当前申请不满足该操作条件。"),
    ADMISSION_RECHECK_REQUIRED(422032, HttpStatus.UNPROCESSABLE_ENTITY, "申请依据已变化，请按当前状态完成人工确认与重检。"),
    VENDOR_SPECIAL_REQUIRED(422033, HttpStatus.UNPROCESSABLE_ENTITY, "食品摊贩专项确认尚未允许继续。"),
    ADMISSION_MATERIAL_REQUIRED(422034, HttpStatus.UNPROCESSABLE_ENTITY, "缺少当前活动条件要求的申请材料或确认。"),
    ONSITE_NOT_ALLOWED(422035, HttpStatus.UNPROCESSABLE_ENTITY, "当前现场事实不满足该操作条件。"),
    ONSITE_RECHECK_REQUIRED(422036, HttpStatus.UNPROCESSABLE_ENTITY, "资格或参加决定已变化，暂停未执行后续并转人工处理。"),
    RECTIFICATION_NOT_ALLOWED(422037, HttpStatus.UNPROCESSABLE_ENTITY, "当前整改事项不满足该操作条件。"),
    ONSITE_DEADLINE_REQUIRED(422038, HttpStatus.UNPROCESSABLE_ENTITY, "整改期限须在主办方管理员明确设置的边界内。"),
    CLOSEOUT_NOT_ALLOWED(422039, HttpStatus.UNPROCESSABLE_ENTITY, "事实结束后才可形成结束检查；取消或终止须存在待核对事实。"),
    CLOSEOUT_UNRESOLVED(422040, HttpStatus.UNPROCESSABLE_ENTITY, "请按三类未解决异常选择正常完成或最小归档。"),
    CLOSEOUT_FINAL(422041, HttpStatus.UNPROCESSABLE_ENTITY, "须先进行结束检查；已形成的完成或最小归档结果不可覆写。"),
    PUBLICATION_CONFIRMATION_REQUIRED(422042, HttpStatus.UNPROCESSABLE_ENTITY, "公开须满足本场依据及当前阶段的显式确认。"),
    INVITATION_ALREADY_USED(422043, HttpStatus.UNPROCESSABLE_ENTITY, "邀请已被使用，不能重复接受。"),
    INVITATION_EXPIRED(422044, HttpStatus.UNPROCESSABLE_ENTITY, "邀请已过期，无法接受。"),

    INTERNAL_ERROR(500001, HttpStatus.INTERNAL_SERVER_ERROR, "系统暂不可用。"),

    DEPENDENCY_UNAVAILABLE(503001, HttpStatus.SERVICE_UNAVAILABLE, "依赖服务暂不可用。"),
    REQUIRED_TODO_UNAVAILABLE(503002, HttpStatus.SERVICE_UNAVAILABLE, "关键责任待办暂不可用。"),
    MATERIAL_OBJECT_UNAVAILABLE(503003, HttpStatus.SERVICE_UNAVAILABLE, "材料对象暂不可用。"),
    MATERIAL_ACCESS_AUDIT_UNAVAILABLE(503004, HttpStatus.SERVICE_UNAVAILABLE, "材料访问审计暂不可用。"),
    AI_UNAVAILABLE(503005, HttpStatus.SERVICE_UNAVAILABLE, "AI 辅助依赖暂不可用。"),

    FILE_SCOPE_DENIED(403004, HttpStatus.FORBIDDEN, "文件不属于当前认证范围。"),
    PASSWORD_CHANGE_REQUIRED(403005, HttpStatus.FORBIDDEN, "首次登录须先修改初始密码。"),
    TOO_MANY_REQUESTS(429001, HttpStatus.TOO_MANY_REQUESTS, "登录尝试过于频繁，请稍后再试。");

    private final Integer code;
    private final HttpStatus httpStatus;
    private final String defaultMsg;

    ErrorCode(Integer code, HttpStatus httpStatus, String defaultMsg) {
        if (code / 1000 != httpStatus.value()) {
            throw new IllegalArgumentException("错误码前缀必须匹配 HTTP 状态：" + code);
        }
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMsg = defaultMsg;
    }

    public Integer getCode() {
        return code;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }

    public String getDefaultMsg() {
        return defaultMsg;
    }
}
