package com.zcx.common.api;

import com.zcx.common.web.RequestIdContext;

/** 统一成功响应包络。 */
public record ApiResponse<T>(T data, String requestId) {

    public static <T> ApiResponse<T> of(T data) {
        return new ApiResponse<>(data, RequestIdContext.current());
    }
}
