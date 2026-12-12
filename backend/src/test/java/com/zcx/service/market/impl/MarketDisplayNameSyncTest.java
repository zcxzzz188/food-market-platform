package com.zcx.service.market.impl;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** T138 历史索引迁移与 T148 市集单一权威列契约测试。 */
class MarketDisplayNameSyncTest {

    @Test
    void foodMarketUpdateUsesSingleNameAndVersionColumn() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("mapper/market/FoodMarketMapper.xml")) {
            assertNotNull(stream);
            String xml = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            int start = xml.indexOf("<update id=\"updateSlice1\">");
            int end = xml.indexOf("</update>", start);
            assertTrue(start > 0 && end > start);
            String updateSql = xml.substring(start, end);
            assertTrue(updateSql.contains("display_name = #{market.displayName}"));
            assertFalse(xml.contains("slice1_"));
            assertTrue(updateSql.contains("version = #{market.version}"));
            assertTrue(updateSql.contains("AND version = #{expectedVersion}"));
            assertFalse(updateSql.contains("version = version + 1"));
        }
    }

    @Test
    void v18MigrationContainsApprovedSixIndexesTwoExactDuplicateDropsAndBothDriftReconciliations() throws Exception {
        Path v18 = Path.of("src/main/resources/db/migration/V18__dm1_indexes_and_market_display_name_reconcile.sql");
        String sql = Files.readString(v18, StandardCharsets.UTF_8);

        assertTrue(sql.contains("ix_todo_source_event_state"));
        assertTrue(sql.contains("ix_onsite_rectification_onsite_state"));
        assertTrue(sql.contains("ix_org_cert_current_status"));
        assertTrue(sql.contains("ix_activity_app_market_status_created"));
        assertTrue(sql.contains("ix_onsite_participation_market_attendance"));
        assertTrue(sql.contains("ix_participation_publication_state_period"));

        // 只删除实测 100% 完全重复的 2 个索引，保留左前缀索引
        assertTrue(sql.contains("DROP INDEX ix_merchant_material_subject ON merchant_certification_material"));
        assertTrue(sql.contains("DROP INDEX ix_merchant_material_qualification ON merchant_certification_material"));
        assertFalse(sql.contains("DROP INDEX idx_org_cert_material_case"));
        assertFalse(sql.contains("DROP INDEX ix_account_role_account_id"));

        // 非 NULL 16 条与 NULL 安全额外 2 条校平语句均在列
        assertTrue(sql.contains("SET display_name = slice1_display_name"));
        assertTrue(sql.contains("SET slice1_display_name = display_name"));
    }
}
