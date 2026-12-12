package com.zcx.common.exception;

/** S0/S1 统一的中性业务失败工厂。 */
public final class ApiExceptions {

    private ApiExceptions() {
    }

    public static BusinessException validation(String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, message);
    }

    public static BusinessException unauthenticated() {
        return new BusinessException(ErrorCode.UNAUTHENTICATED);
    }

    public static BusinessException authenticationFailed() {
        return new BusinessException(ErrorCode.AUTHENTICATION_FAILED);
    }

    public static BusinessException refreshRejected() {
        return new BusinessException(ErrorCode.REFRESH_REJECTED);
    }

    public static BusinessException csrfRejected() {
        return new BusinessException(ErrorCode.CSRF_REJECTED);
    }

    public static BusinessException forbidden() {
        return new BusinessException(ErrorCode.FORBIDDEN);
    }

    public static BusinessException passwordChangeRequired() {
        return new BusinessException(ErrorCode.PASSWORD_CHANGE_REQUIRED);
    }

    public static BusinessException tooManyRequests(String message) {
        return new BusinessException(ErrorCode.TOO_MANY_REQUESTS, message);
    }

    public static BusinessException notFound() {
        return new BusinessException(ErrorCode.FORBIDDEN_OR_NOT_FOUND);
    }

    public static BusinessException conflict(String code) {
        return new BusinessException(ErrorCode.valueOf(code));
    }

    public static BusinessException businessPrecondition(String code) {
        return new BusinessException(ErrorCode.valueOf(code));
    }

    public static BusinessException concurrencyConflict() {
        return new BusinessException(ErrorCode.CONCURRENCY_CONFLICT);
    }

    public static BusinessException contextUnavailable() {
        return new BusinessException(ErrorCode.CONTEXT_UNAVAILABLE);
    }

    public static BusinessException reviewerNotAuthorized() {
        return new BusinessException(ErrorCode.REVIEWER_NOT_AUTHORIZED);
    }

    public static BusinessException invalidQuery(String message) {
        return new BusinessException(ErrorCode.INVALID_QUERY, message);
    }

    public static BusinessException requiredTodoUnavailable() {
        return new BusinessException(ErrorCode.REQUIRED_TODO_UNAVAILABLE);
    }

    public static BusinessException dependencyUnavailable() {
        return new BusinessException(ErrorCode.DEPENDENCY_UNAVAILABLE);
    }

    public static BusinessException materialObjectUnavailable() {
        return new BusinessException(ErrorCode.MATERIAL_OBJECT_UNAVAILABLE);
    }

    public static BusinessException materialAccessAuditUnavailable() {
        return new BusinessException(ErrorCode.MATERIAL_ACCESS_AUDIT_UNAVAILABLE);
    }
}
