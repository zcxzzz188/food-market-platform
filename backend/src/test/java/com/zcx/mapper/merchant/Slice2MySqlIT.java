package com.zcx.mapper.merchant;

import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

    /** 真实 MySQL/Flyway Slice 2 结构与前向修复验证；不使用 Mock 或 HTTP 替身。 */
@SpringBootTest
@ActiveProfiles("local")
class Slice2MySqlIT {

    private static final Set<String> REQUIRED_TABLES = Set.of(
            "merchant", "merchant_registration_history", "merchant_subject_certification",
            "merchant_qualification_certification", "merchant_certification_material",
            "merchant_certification_review", "merchant_qualification_subject_gate_history",
            "file_metadata", "merchant_certification_material_file_link", "ai_processing_task",
            "ai_task_input", "ai_assistance_result");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void validatesFlywayV9AndSlice2Tables() {
        String highest = jdbcTemplate.queryForObject(
                "SELECT version FROM flyway_schema_history WHERE success = 1 "
                        + "ORDER BY installed_rank DESC LIMIT 1", String.class);
        assertEquals("9", highest);
        Integer failed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 0", Integer.class);
        assertEquals(0, failed);

        Set<String> actual = jdbcTemplate.queryForList(
                        "SELECT table_name FROM information_schema.tables "
                                + "WHERE table_schema = DATABASE() AND table_name IN ("
                                + "'merchant','merchant_registration_history','merchant_subject_certification',"
                                + "'merchant_qualification_certification','merchant_certification_material',"
                                + "'merchant_certification_review','merchant_qualification_subject_gate_history',"
                                + "'file_metadata','merchant_certification_material_file_link','ai_processing_task',"
                                + "'ai_task_input','ai_assistance_result')", String.class)
                .stream().collect(Collectors.toUnmodifiableSet());
        assertEquals(REQUIRED_TABLES, actual);
        Integer foreignKeys = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.table_constraints "
                        + "WHERE constraint_schema = DATABASE() AND constraint_type = 'FOREIGN KEY' "
                        + "AND table_name IN ('merchant','merchant_subject_certification',"
                        + "'merchant_qualification_certification','merchant_certification_material',"
                        + "'merchant_certification_review','file_metadata',"
                        + "'merchant_certification_material_file_link','ai_processing_task','ai_task_input',"
                        + "'ai_assistance_result')", Integer.class);
        assertTrue(foreignKeys >= 15);
        Integer ownerColumns = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() "
                        + "AND table_name='file_metadata' AND column_name='owner_account_id'", Integer.class);
        assertEquals(1, ownerColumns);
    }
}
