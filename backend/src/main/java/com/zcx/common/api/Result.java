package com.zcx.common.api;

import com.zcx.common.exception.ErrorCode;

/** 对外统一响应合同；请求关联标识只通过响应头返回。 */
public record Result<T>(Integer code, String msg, T data) {

    private static final Integer SUCCESS_CODE = 200;

    public static <T> Result<T> success(T data) {
        return new Result<>(SUCCESS_CODE, "操作成功", data);
    }

    public static Result<Void> success() {
        return success(null);
    }

    public static Result<Void> failure(ErrorCode errorCode) {
        return failure(errorCode, errorCode.getDefaultMsg());
    }

    public static Result<Void> failure(ErrorCode errorCode, String message) {
        return new Result<>(errorCode.getCode(), message, null);
    }
}
