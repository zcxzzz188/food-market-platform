package com.zcx.common.exception;

import org.springframework.http.HttpStatus;

/** Slice 0 统一的中性业务失败工厂。 */
public final class ApiExceptions {

    private ApiExceptions() {
    }

    public static ApiException validation(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message);
    }

    public static ApiException unauthenticated() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "身份验证失败。");
    }

    public static ApiException authenticationFailed() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_FAILED", "认证失败。");
    }

    public static ApiException refreshRejected() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_REJECTED", "刷新凭据不可用。");
    }

    public static ApiException csrfRejected() {
        return new ApiException(HttpStatus.FORBIDDEN, "CSRF_REJECTED", "请求校验失败。");
    }

    public static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "无权执行该操作。");
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "FORBIDDEN_OR_NOT_FOUND", "目标不可访问。");
    }

    public static ApiException conflict(String code) {
        return new ApiException(HttpStatus.CONFLICT, code, "操作冲突，请重新读取后重试。");
    }

    public static ApiException concurrencyConflict() {
        return conflict("CONCURRENCY_CONFLICT");
    }

    public static ApiException contextUnavailable() {
        return new ApiException(HttpStatus.CONFLICT, "CONTEXT_UNAVAILABLE", "当前身份范围不可用。");
    }

    public static ApiException reviewerNotAuthorized() {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                "REVIEWER_NOT_AUTHORIZED", "被指定人员不满足当前责任条件。");
    }

    public static ApiException invalidQuery(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_QUERY", message);
    }

    public static ApiException requiredTodoUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "REQUIRED_TODO_UNAVAILABLE", "关键责任待办暂不可用。");
    }

    public static ApiException dependencyUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "DEPENDENCY_UNAVAILABLE", "依赖服务暂不可用。");
    }
}
