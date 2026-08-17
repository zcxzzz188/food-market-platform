package com.zcx.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 正式 OpenAPI 文件覆盖 Slice 0 冻结的 15 个路径模板和 16 个操作。 */
class Slice0OpenApiContractTest {

    private static final Path OPENAPI = Path.of("src/main/resources/openapi/slice-0.yaml");

    @Test
    void exposesOnlyTheApprovedSlice0Operations() throws IOException {
        String yaml = Files.readString(OPENAPI);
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
    }
}
