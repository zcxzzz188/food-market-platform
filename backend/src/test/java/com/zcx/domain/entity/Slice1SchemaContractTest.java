package com.zcx.domain.entity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Slice 1 仅允许 V3 前向迁移，并固定对象元数据、历史和旧数据不回填边界。 */
class Slice1SchemaContractTest {

    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V3__slice1_org_market.sql");
    private static final Path FORWARD_MIGRATION =
            Path.of("src/main/resources/db/migration/V4__slice1_org_certification_contract_fix.sql");

    @Test
    void createsTheApprovedSlice1Facts() throws IOException {
        String sql = Files.readString(MIGRATION);
        assertTrue(sql.contains("CREATE TABLE organizer_certification_current"));
        assertTrue(sql.contains("CREATE TABLE organizer_certification_case"));
        assertTrue(sql.contains("CREATE TABLE organizer_certification_material"));
        assertTrue(sql.contains("CREATE TABLE organizer_certification_history"));
        assertTrue(sql.contains("CREATE TABLE food_market_application_policy"));
        assertTrue(sql.contains("CREATE TABLE food_market_lifecycle_history"));
        assertTrue(sql.contains("CREATE TABLE food_market_publication_history"));
        assertTrue(sql.contains("ALTER TABLE food_market"));
        assertTrue(sql.contains("slice1_lifecycle_status"));
        assertTrue(sql.contains("JSON_VALID"));
        assertTrue(sql.contains("10485760"));
        assertTrue(sql.contains("NOT LIKE '%://%'"));
        assertFalse(sql.contains("INSERT INTO food_market"));
        assertFalse(sql.contains("UPDATE food_market"));
        assertFalse(sql.contains("CREATE TABLE merchant_application"));
        assertFalse(sql.contains("CREATE TABLE merchant_participation"));
    }

    @Test
    void fixesOnlyTheCertificationDecisionContractForward() throws IOException {
        String sql = Files.readString(FORWARD_MIGRATION);
        assertTrue(sql.contains("ALTER TABLE organizer_certification_case"));
        assertTrue(sql.contains("DROP CHECK chk_org_cert_decision"));
        assertTrue(sql.contains("MODIFY COLUMN decision_code VARCHAR(32)"));
        assertTrue(sql.contains("'CORRECTION_REQUIRED', 'APPROVED', 'REJECTED'"));
        assertTrue(sql.contains("ADD CONSTRAINT chk_org_cert_decision"));
        assertFalse(sql.contains("INSERT INTO"));
        assertFalse(sql.contains("UPDATE "));
        assertFalse(sql.contains("DELETE FROM"));
    }
}
