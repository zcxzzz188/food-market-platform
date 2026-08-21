package com.zcx.domain.entity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Slice 2 只允许新增 V5 前向迁移，并固定核心事实、私有对象绑定和 AI 结果边界。 */
class Slice2SchemaContractTest {

    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V5__slice2_merchant_certification_ai.sql");

    @Test
    void createsApprovedSlice2FactsWithoutBackfill() throws IOException {
        String sql = Files.readString(MIGRATION);
        assertTrue(sql.contains("CREATE TABLE merchant ("));
        assertTrue(sql.contains("CREATE TABLE merchant_registration_history"));
        assertTrue(sql.contains("CREATE TABLE merchant_subject_certification"));
        assertTrue(sql.contains("CREATE TABLE merchant_qualification_certification"));
        assertTrue(sql.contains("CREATE TABLE merchant_certification_material"));
        assertTrue(sql.contains("CREATE TABLE merchant_certification_review"));
        assertTrue(sql.contains("CREATE TABLE merchant_qualification_subject_gate_history"));
        assertTrue(sql.contains("CREATE TABLE file_metadata"));
        assertTrue(sql.contains("CREATE TABLE merchant_certification_material_file_link"));
        assertTrue(sql.contains("CREATE TABLE ai_processing_task"));
        assertTrue(sql.contains("CREATE TABLE ai_task_input"));
        assertTrue(sql.contains("CREATE TABLE ai_assistance_result"));
        assertTrue(sql.contains("JSON_VALID"));
        assertTrue(sql.contains("10485760"));
        assertTrue(sql.contains("GENERATED ALWAYS AS"));
        assertFalse(sql.contains("INSERT INTO"));
        assertFalse(sql.contains("UPDATE "));
        assertFalse(sql.contains("DELETE FROM"));
        assertFalse(sql.contains("CREATE TABLE merchant_application"));
        assertFalse(sql.contains("CREATE TABLE merchant_participation"));
    }
}
