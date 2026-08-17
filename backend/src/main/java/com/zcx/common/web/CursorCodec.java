package com.zcx.common.web;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.springframework.stereotype.Component;

/** 将内部自增游标封装为不可直接当作 API ID 使用的分页游标。 */
@Component
public class CursorCodec {

    private static final String PREFIX = "v1:";

    public Long decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        if (cursor.length() > 256) {
            throw new IllegalArgumentException("cursor too long");
        }
        try {
            String value = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.US_ASCII);
            if (!value.startsWith(PREFIX)) {
                throw new IllegalArgumentException("cursor prefix rejected");
            }
            long id = Long.parseLong(value.substring(PREFIX.length()));
            if (id <= 0) {
                throw new IllegalArgumentException("cursor value rejected");
            }
            return id;
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("cursor rejected", exception);
        }
    }

    public String encode(Long id) {
        if (id == null) {
            return null;
        }
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((PREFIX + id).getBytes(StandardCharsets.US_ASCII));
    }
}
