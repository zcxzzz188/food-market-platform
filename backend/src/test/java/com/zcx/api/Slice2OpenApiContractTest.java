package com.zcx.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Slice 2 OpenAPI 路径、幂等头和私有对象引用格式门禁。 */
class Slice2OpenApiContractTest {

    private static final Path OPENAPI = Path.of("src/main/resources/openapi/slice-2.yaml");

    @Test
    void exposesOnlyTheApprovedSlice2Paths() throws IOException {
        String yaml = Files.readString(OPENAPI);
        assertEquals(11, yaml.lines().filter(line -> line.startsWith("  /api/v1/")).count());
        assertTrue(yaml.contains("Idempotency-Key"));
        assertTrue(yaml.contains("Idempotency-Replayed"));
        assertTrue(yaml.contains("X-Request-Id"));
        assertTrue(yaml.contains("^obj_[0-9a-f]{32}$"));
        assertTrue(yaml.contains("AI 结果不直接形成最终认证结论"));
        assertFalse(yaml.contains("/api/v1/merchants/{merchantRef}/certification-summary"));
        assertTrue(yaml.contains("MerchantAiTaskReceipt"));
        assertTrue(yaml.contains("/api/v1/files/upload-intents"));
        assertTrue(yaml.contains("/api/v1/files/{fileRef}/complete"));
        assertTrue(yaml.contains("required: [code, msg, data]"));
        assertTrue(yaml.contains("code: { type: integer, format: int32 }"));
        assertTrue(yaml.contains("msg: { type: string }"));
        assertFalse(yaml.contains("message:"));
        assertFalse(yaml.contains("requestId:"));
        assertTrue(yaml.contains("enum: [FIXED_FOOD_MERCHANT, FOOD_STALL]"));
        assertFalse(yaml.contains("STALL_FOOD_MERCHANT"));
        assertTrue(yaml.contains("multipart/form-data"));
        assertTrue(yaml.contains("FileUploadCompletionRequest"));
        assertTrue(yaml.contains("format: binary"));
    }
}
