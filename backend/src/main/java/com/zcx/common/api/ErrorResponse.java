package com.zcx.common.api;

import java.util.List;

/** 统一错误响应；不携带 SQL、堆栈、Token 或跨租户详情。 */
public record ErrorResponse(String code, String message, String requestId,
                            List<FieldErrorView> fieldErrors) {

    public record FieldErrorView(String field, String code) {
    }
}
