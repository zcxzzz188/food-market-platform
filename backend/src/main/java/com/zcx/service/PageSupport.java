package com.zcx.service;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.web.CursorCodec;
import java.util.List;
import java.util.function.Function;

/** Slice 0 统一游标分页参数和下一页游标。 */
public final class PageSupport {

    private PageSupport() {
    }

    public static int size(Integer requested) {
        int value = requested == null ? 20 : requested;
        if (value < 1 || value > 100) {
            throw ApiExceptions.invalidQuery("page[size] 超出允许范围。");
        }
        return value;
    }

    public static Long after(CursorCodec codec, String cursor) {
        try {
            return codec.decode(cursor);
        } catch (IllegalArgumentException exception) {
            throw ApiExceptions.invalidQuery("page[after] 无效。");
        }
    }

    public static <T> String nextAfter(CursorCodec codec,
                                       List<T> rows,
                                       int requestedSize,
                                       Function<T, Long> idReader) {
        if (rows.size() < requestedSize || rows.isEmpty()) {
            return null;
        }
        return codec.encode(idReader.apply(rows.get(rows.size() - 1)));
    }
}
