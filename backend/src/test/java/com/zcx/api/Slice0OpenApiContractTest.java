package com.zcx.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 正式 OpenAPI 文件覆盖 Slice 0 冻结的 15 个路径模板和 16 个操作。 */
class Slice0OpenApiContractTest {

    private static final Path OPENAPI = Path.of("src/main/resources/openapi/slice-0.yaml");

    @Test
    void exposesOnlyTheApprovedSlice0Operations() throws IOException {
        String yaml = Files.readString(OPENAPI);
        Object parsed = new Yaml().load(yaml);
        assertTrue(yaml.startsWith("openapi: 3.1.0"));
        assertTrue(yaml.contains("version: 1.0.0-slice0"));
        assertEquals(16, yaml.lines().filter(line -> line.strip().startsWith("operationId:")).count());
        assertEquals(15, yaml.lines().filter(line -> line.startsWith("  /")).count());
        assertFalse(yaml.contains("/audit/all"));
        assertFalse(yaml.contains("tenantId"));
        assertTrue(yaml.contains("/api/v1"));
        assertTrue(yaml.contains("Idempotency-Key"));
        assertTrue(yaml.contains("X-CSRF-Token"));
        assertTrue(yaml.contains("RS256"));
        assertTrue(yaml.contains("refreshCookie"));
        assertTrue(yaml.contains("name: pageNum"));
        assertTrue(yaml.contains("name: pageSize"));
        assertTrue(yaml.contains("default: 10"));
        assertTrue(yaml.contains("required: [code, msg, data]"));
        assertTrue(countSuccessConstCodes(parsed) > 0, "Slice 0 must declare at least one success Result const");
        assertFalse(yaml.contains("const: 200000"), "Slice 0 must not retain the legacy success const");
        assertTrue(yaml.contains("X-Request-Id"));
        assertFalse(yaml.contains("page[after]"));
        assertFalse(yaml.contains("page[size]"));
        assertFalse(yaml.contains("nextAfter"));
        assertFalse(yaml.contains("requestId:"));
        assertFalse(yaml.contains("fieldErrors"));
    }

    private static int countSuccessConstCodes(Object node) {
        int count = 0;
        if (node instanceof Map<?, ?> map) {
            Object properties = map.get("properties");
            if (properties instanceof Map<?, ?> propertyMap) {
                Object code = propertyMap.get("code");
                if (code instanceof Map<?, ?> codeMap && codeMap.containsKey("const")) {
                    assertEquals(200, ((Number) codeMap.get("const")).intValue(),
                            "every OpenAPI success Result const must be 200");
                    count++;
                }
            }
            for (Object value : map.values()) {
                count += countSuccessConstCodes(value);
            }
        } else if (node instanceof Iterable<?> iterable) {
            for (Object value : iterable) {
                count += countSuccessConstCodes(value);
            }
        }
        return count;
    }
}
