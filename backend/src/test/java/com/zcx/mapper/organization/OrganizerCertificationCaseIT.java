package com.zcx.mapper.organization;

import com.zcx.common.exception.BusinessException;
import com.zcx.domain.dto.organization.OrganizerCertificationDecisionRequest;
import com.zcx.domain.entity.organization.OrganizerCertificationCase;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.organization.OrganizerCertificationService;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 真实 MySQL 验证认证案件布尔映射及 CORRECTION_REQUIRED 决策链路。 */
@SpringBootTest
@ActiveProfiles("local")
class OrganizerCertificationCaseIT {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OrganizerCertificationCaseMapper caseMapper;

    @Autowired
    private OrganizerCertificationService certificationService;

    @Test
    void mapsCurrentProcessTrueAndFalseFromMySql() {
        Fixture fixture = fixture("mapping");
        String currentCaseRef = ref("case");
        String historicalCaseRef = ref("case");
        insertCase(fixture, currentCaseRef, "UNDER_REVIEW", true);
        insertCase(fixture, historicalCaseRef, "CLOSED", false);

        OrganizerCertificationCase current = caseMapper.selectByRefAndOrganizerForUpdate(
                currentCaseRef, fixture.organizerRef());
        OrganizerCertificationCase historical = caseMapper.selectByRefAndOrganizerForUpdate(
                historicalCaseRef, fixture.organizerRef());

        assertNotNull(current);
        assertNotNull(historical);
        assertTrue(current.isCurrentProcess());
        assertEquals(false, historical.isCurrentProcess());
    }

    @Test
    void decidesCorrectionRequiredAfterReadingCurrentCaseFromMySql() {
        Fixture fixture = fixture("decision");
        String caseRef = ref("case");
        String certificationRef = ref("cert");
        LocalDateTime validFrom = LocalDateTime.of(2026, 8, 1, 10, 0);
        LocalDateTime validUntil = LocalDateTime.of(2027, 8, 1, 10, 0);
        jdbcTemplate.update("""
                INSERT INTO organizer_certification_current (
                    organizer_ref, current_effect_status, current_certification_ref,
                    current_case_ref, current_valid_from, current_valid_until,
                    process_kind, process_status, version, updated_at
                ) VALUES (?, 'APPROVED_VALID', ?, ?, ?, ?, 'FIRST', 'IN_REVIEW', 0, ?)
                """,
                fixture.organizerRef(), certificationRef, caseRef, validFrom, validUntil, LocalDateTime.now());
        insertCase(fixture, caseRef, "UNDER_REVIEW", true);

        OrganizerCertificationDecisionRequest request = new OrganizerCertificationDecisionRequest();
        request.setCaseRef(caseRef);
        request.setExpectedVersion(0L);
        request.setDecisionCode("CORRECTION_REQUIRED");
        request.setReason("请补正认证材料");

        certificationService.decide(
                new SecurityPrincipal(fixture.accountId(), fixture.accountRef(), ref("fam")),
                fixture.organizerRef(), request, "case-it-" + UUID.randomUUID());

        Map<String, Object> current = jdbcTemplate.queryForMap("""
                SELECT current_effect_status, current_certification_ref,
                       process_status, version
                FROM organizer_certification_current
                WHERE organizer_ref = ?
                """, fixture.organizerRef());
        Map<String, Object> decidedCase = jdbcTemplate.queryForMap("""
                SELECT case_status, is_current_process, decision_code, decision_reason
                FROM organizer_certification_case
                WHERE case_ref = ?
                """, caseRef);
        Map<String, Object> audit = jdbcTemplate.queryForMap("""
                SELECT request_fingerprint
                FROM audit_log
                WHERE action_code = 'ORGANIZER_CERTIFICATION_DECIDED'
                  AND target_ref = ?
                ORDER BY audit_log_id DESC
                LIMIT 1
                """, caseRef);

        assertEquals("APPROVED_VALID", current.get("current_effect_status"));
        assertEquals(certificationRef, current.get("current_certification_ref"));
        assertEquals("CORRECTION_REQUIRED", current.get("process_status"));
        assertEquals(1L, ((Number) current.get("version")).longValue());
        assertEquals("CORRECTION_REQUIRED", decidedCase.get("case_status"));
        assertEquals(true, decidedCase.get("is_current_process"));
        assertEquals("CORRECTION_REQUIRED", decidedCase.get("decision_code"));
        assertEquals("请补正认证材料", decidedCase.get("decision_reason"));
        String requestFingerprint = (String) audit.get("request_fingerprint");
        assertEquals(64, requestFingerprint.length());
        assertTrue(requestFingerprint.matches("[0-9a-f]{64}"));
        assertFalse(requestFingerprint.contains("CORRECTION_REQUIRED"));
        assertEquals(1L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM todo_item WHERE source_event_key = ?", Long.class, caseRef));
        assertEquals(1L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action_code = 'ORGANIZER_CERTIFICATION_DECIDED' "
                        + "AND target_ref = ?", Long.class, caseRef));
    }

    @Test
    void rejectsHistoricalCaseFromDecisionPathWhenCurrentProcessIsFalse() {
        Fixture fixture = fixture("historical");
        String currentCaseRef = ref("case");
        String historicalCaseRef = ref("case");
        jdbcTemplate.update("""
                INSERT INTO organizer_certification_current (
                    organizer_ref, current_effect_status, process_kind, process_status, version, updated_at
                ) VALUES (?, 'NOT_SUBMITTED', 'FIRST', 'IN_REVIEW', 0, ?)
                """, fixture.organizerRef(), LocalDateTime.now());
        insertCase(fixture, currentCaseRef, "UNDER_REVIEW", true);
        insertCase(fixture, historicalCaseRef, "CLOSED", false);

        OrganizerCertificationDecisionRequest request = new OrganizerCertificationDecisionRequest();
        request.setCaseRef(historicalCaseRef);
        request.setExpectedVersion(0L);
        request.setDecisionCode("CORRECTION_REQUIRED");
        request.setReason("历史案件不得进入当前审核决策");

        BusinessException exception = assertThrows(BusinessException.class, () -> certificationService.decide(
                new SecurityPrincipal(fixture.accountId(), fixture.accountRef(), ref("fam")),
                fixture.organizerRef(), request, "historical-case-it-" + UUID.randomUUID()));

        assertEquals("CERTIFICATION_CASE_NOT_DECIDABLE", exception.getErrorCode().name());
    }

    @Test
    void rollsBackDecisionWhenRequiredAuditInsertFails() {
        Fixture fixture = fixture("audit-rollback");
        String caseRef = ref("case");
        jdbcTemplate.update("""
                INSERT INTO organizer_certification_current (
                    organizer_ref, current_effect_status, current_case_ref,
                    process_kind, process_status, version, updated_at
                ) VALUES (?, 'NOT_SUBMITTED', ?, 'FIRST', 'IN_REVIEW', 0, ?)
                """, fixture.organizerRef(), caseRef, LocalDateTime.now());
        insertCase(fixture, caseRef, "UNDER_REVIEW", true);

        OrganizerCertificationDecisionRequest request = new OrganizerCertificationDecisionRequest();
        request.setCaseRef(caseRef);
        request.setExpectedVersion(0L);
        request.setDecisionCode("CORRECTION_REQUIRED");
        request.setReason("故意触发 required audit 失败");

        String rootPassword = System.getenv("SLICE0_GATE_ROOT_PASSWORD");
        assertNotNull(rootPassword);
        JdbcTemplate privilegedJdbcTemplate = new JdbcTemplate(new DriverManagerDataSource(
                System.getenv("APP_DB_URL"), "root", rootPassword));
        String triggerName = ref("trg");
        privilegedJdbcTemplate.execute(("""
                CREATE TRIGGER %s
                BEFORE INSERT ON audit_log
                FOR EACH ROW
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced audit failure'
                """).formatted(triggerName));
        try {
            assertThrows(DataAccessException.class, () -> certificationService.decide(
                    new SecurityPrincipal(fixture.accountId(), fixture.accountRef(), ref("fam")),
                    fixture.organizerRef(), request, "audit-rollback-it-" + UUID.randomUUID()));

            Map<String, Object> current = jdbcTemplate.queryForMap("""
                    SELECT current_effect_status, process_status, version
                    FROM organizer_certification_current
                    WHERE organizer_ref = ?
                    """, fixture.organizerRef());
            Map<String, Object> certificationCase = jdbcTemplate.queryForMap("""
                    SELECT case_status, is_current_process, decision_code, version
                    FROM organizer_certification_case
                    WHERE case_ref = ?
                    """, caseRef);

            assertEquals("NOT_SUBMITTED", current.get("current_effect_status"));
            assertEquals("IN_REVIEW", current.get("process_status"));
            assertEquals(0L, ((Number) current.get("version")).longValue());
            assertEquals("UNDER_REVIEW", certificationCase.get("case_status"));
            assertEquals(true, certificationCase.get("is_current_process"));
            assertNull(certificationCase.get("decision_code"));
            assertEquals(0L, ((Number) certificationCase.get("version")).longValue());
            assertEquals(0L, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM todo_item WHERE source_event_key = ?", Long.class, caseRef));
            assertEquals(0L, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM audit_log WHERE target_ref = ?", Long.class, caseRef));
        } finally {
            privilegedJdbcTemplate.execute("DROP TRIGGER " + triggerName);
        }
    }

    private Fixture fixture(String suffix) {
        String accountRef = ref("acct");
        String loginIdentifier = "case-it-" + suffix + "-" + UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                INSERT INTO user_account (
                    login_identifier, password_hash, account_status_code,
                    created_at, updated_at, account_ref
                ) VALUES (?, 'hash-not-secret', 'ACTIVE', ?, ?, ?)
                """, loginIdentifier, now, now, accountRef);
        Long accountId = jdbcTemplate.queryForObject(
                "SELECT account_id FROM user_account WHERE account_ref = ?", Long.class, accountRef);
        String organizerRef = ref("org");
        jdbcTemplate.update("""
                INSERT INTO organizer (
                    organizer_ref, display_name, created_by_account_id,
                    version, created_at, updated_at
                ) VALUES (?, ?, ?, 0, ?, ?)
                """, organizerRef, "案件映射测试组织", accountId, now, now);
        Long roleId = jdbcTemplate.queryForObject(
                "SELECT role_id FROM business_role WHERE role_code = 'PLATFORM_ADMIN'", Long.class);
        jdbcTemplate.update("""
                INSERT INTO account_role (account_id, role_id, effective_at, revoked_at, created_at)
                VALUES (?, ?, ?, NULL, ?)
                """, accountId, roleId, now.minusMinutes(1), now);
        return new Fixture(accountId, accountRef, organizerRef);
    }

    private void insertCase(Fixture fixture, String caseRef, String status, boolean currentProcess) {
        jdbcTemplate.update("""
                INSERT INTO organizer_certification_case (
                    case_ref, organizer_ref, case_kind, case_status,
                    is_current_process, submitted_by_account_ref, submitted_at, version
                ) VALUES (?, ?, 'FIRST', ?, ?, ?, ?, 0)
                """, caseRef, fixture.organizerRef(), status, currentProcess,
                fixture.accountRef(), LocalDateTime.now());
    }

    private String ref(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "");
    }

    private record Fixture(Long accountId, String accountRef, String organizerRef) {
    }
}
