package com.zcx.common.api;

import java.util.List;

/** 仅返回范围过滤后的游标分页结果。 */
public record PageResponse<T>(List<T> data, Page page, String requestId) {

    public static <T> PageResponse<T> of(List<T> data, String nextAfter, int size) {
        return new PageResponse<>(data, new Page(nextAfter, size),
                com.zcx.common.web.RequestIdContext.current());
    }

    public record Page(String nextAfter, int size) {
    }
}
