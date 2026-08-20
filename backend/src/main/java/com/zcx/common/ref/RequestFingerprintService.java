package com.zcx.common.ref;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.zcx.common.exception.ApiExceptions;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/** 将业务请求语义规范化后生成固定 64 位小写 SHA-256 指纹。 */
@Component
public class RequestFingerprintService {

    private final ObjectMapper canonicalObjectMapper;

    public RequestFingerprintService(ObjectMapper objectMapper) {
        this.canonicalObjectMapper = objectMapper.copy()
                .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    }

    public String fingerprint(Object requestSemantics) {
        if (requestSemantics instanceof String text) {
            return Sha256.hex(text);
        }
        try {
            Object genericValue = canonicalObjectMapper.convertValue(requestSemantics, Object.class);
            String canonicalJson = canonicalObjectMapper.writeValueAsString(canonicalize(genericValue));
            return Sha256.hex(canonicalJson);
        } catch (IllegalArgumentException | JsonProcessingException exception) {
            throw ApiExceptions.validation("请求指纹生成失败。");
        }
    }

    private Object canonicalize(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((key, item) -> sorted.put(String.valueOf(key), canonicalize(item)));
            return sorted;
        }
        if (value instanceof Collection<?> collection) {
            List<Object> normalized = new ArrayList<>(collection.size());
            collection.forEach(item -> normalized.add(canonicalize(item)));
            return normalized;
        }
        return value;
    }
}
