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
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 真实 MySQL 验证认证案件布尔映射及 CORRECTION_REQUIRED 决策链路。 */
@SpringBootTest
@ActiveProfiles("it")
class OrganizerCertificationCaseIT extends com.zcx.support.IsolatedTestDatabaseGuard {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OrganizerCertificationCaseMapper caseMapper;

    @Autowired
    private OrganizerCertificationService certificationService;

    @Test
    @org.springframework.transaction.annotation.Transactional
    void materialJoinReadsCorrectCaseAndRecordsAccessAudit() {
        Fixture fixture = fixture("material-access");
        String caseRef = ref("case");
        String materialRef = ref("mat");
        String objectRef = ref("obj");
        insertCase(fixture, caseRef, "UNDER_REVIEW", true);
        LocalDateTime submittedAt = LocalDateTime.now(java.time.ZoneOffset.UTC);
        jdbcTemplate.update("""
                INSERT INTO file_metadata
                  (owner_account_id,object_ref,object_key,object_mime,object_size_bytes,object_sha256,
                   lifecycle_status_code,created_at,updated_at,version)
                VALUES (?,?,?,'image/png',68,?,'BOUND',?,?,0)
                """, fixture.accountId(), objectRef, objectRef, "a".repeat(64), submittedAt, submittedAt);
        jdbcTemplate.update("""
                INSERT INTO organizer_certification_material
                  (material_ref,case_id,material_code,material_version,file_metadata_id,
                   submission_status,visibility_class,submitted_by_account_id,submitted_at)
                VALUES (?,(SELECT case_id FROM organizer_certification_case WHERE case_ref=?),
                        'MAT-ORG-001',1,(SELECT file_metadata_id FROM file_metadata WHERE object_ref=?),
                        'SUBMITTED','ORGANIZER_OWN',?,?)
                """, materialRef, caseRef, objectRef, fixture.accountId(), submittedAt);
        com.zcx.common.web.RequestIdContext.set("t107-material-access");
        try {
            OrganizerCertificationService.MaterialAccess access = certificationService.authorizeMaterial(
                    new SecurityPrincipal(fixture.accountId(), fixture.accountRef(), ref("fam")),
                    fixture.organizerRef(), materialRef);
            assertEquals(objectRef, access.objectRef());
            assertEquals(68L, access.sizeBytes());
            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM audit_log
                    WHERE target_ref=? AND result_resource_ref=? AND request_id='t107-material-access'
                      AND action_code='ORGANIZER_CERTIFICATION_MATERIAL_ACCESS_AUTHORIZED'
                    """, Integer.class, materialRef, objectRef));
        } finally {
            com.zcx.common.web.RequestIdContext.clear();
        }
    }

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
        insertCase(fixture, caseRef, "UNDER_REVIEW", true);
        jdbcTemplate.update("""
                UPDATE organizer
                SET cert_effect_status='APPROVED_VALID', current_certification_ref=?,
                    current_case_id=(SELECT case_id FROM organizer_certification_case WHERE case_ref=?),
                    cert_valid_from=?, cert_valid_until=?, cert_process_kind='FIRST',
                    cert_process_status='IN_REVIEW', cert_version=0, cert_updated_at=?
                WHERE organizer_ref=?
                """, certificationRef, caseRef, validFrom, validUntil,
                LocalDateTime.now(java.time.ZoneOffset.UTC), fixture.organizerRef());

        OrganizerCertificationDecisionRequest request = new OrganizerCertificationDecisionRequest();
        request.setCaseRef(caseRef);
        request.setExpectedVersion(0L);
        request.setDecisionCode("CORRECTION_REQUIRED");
        request.setReason("请补正认证材料");

        certificationService.decide(
                new SecurityPrincipal(fixture.accountId(), fixture.accountRef(), ref("fam")),
                fixture.organizerRef(), request, "case-it-" + UUID.randomUUID());

        Map<String, Object> current = jdbcTemplate.queryForMap("""
                SELECT cert_effect_status, current_certification_ref,
                       cert_process_status, cert_version
                FROM organizer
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

        assertEquals("APPROVED_VALID", current.get("cert_effect_status"));
        assertEquals(certificationRef, current.get("current_certification_ref"));
        assertEquals("CORRECTION_REQUIRED", current.get("cert_process_status"));
        assertEquals(1L, ((Number) current.get("cert_version")).longValue());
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
        insertCase(fixture, currentCaseRef, "UNDER_REVIEW", true);
        jdbcTemplate.update("""
                UPDATE organizer
                SET cert_effect_status='NOT_SUBMITTED',
                    current_case_id=(SELECT case_id FROM organizer_certification_case WHERE case_ref=?),
                    cert_process_kind='FIRST', cert_process_status='IN_REVIEW', cert_version=0, cert_updated_at=?
                WHERE organizer_ref=?
                """, currentCaseRef, LocalDateTime.now(java.time.ZoneOffset.UTC), fixture.organizerRef());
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
        insertCase(fixture, caseRef, "UNDER_REVIEW", true);
        jdbcTemplate.update("""
                UPDATE organizer
                SET cert_effect_status='NOT_SUBMITTED',
                    current_case_id=(SELECT case_id FROM organizer_certification_case WHERE case_ref=?),
                    cert_process_kind='FIRST', cert_process_status='IN_REVIEW', cert_version=0, cert_updated_at=?
                WHERE organizer_ref=?
                """, caseRef, LocalDateTime.now(java.time.ZoneOffset.UTC), fixture.organizerRef());

        OrganizerCertificationDecisionRequest request = new OrganizerCertificationDecisionRequest();
        request.setCaseRef(caseRef);
        request.setExpectedVersion(0L);
        request.setDecisionCode("CORRECTION_REQUIRED");
        request.setReason("故意触发 required audit 失败");

        assertSafeTestSchema(jdbcTemplate.getDataSource());
        JdbcTemplate privilegedJdbcTemplate = jdbcTemplate;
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
                    SELECT cert_effect_status, cert_process_status, cert_version
                    FROM organizer
                    WHERE organizer_ref = ?
                    """, fixture.organizerRef());
            Map<String, Object> certificationCase = jdbcTemplate.queryForMap("""
                    SELECT case_status, is_current_process, decision_code, version
                    FROM organizer_certification_case
                    WHERE case_ref = ?
                    """, caseRef);

            assertEquals("NOT_SUBMITTED", current.get("cert_effect_status"));
            assertEquals("IN_REVIEW", current.get("cert_process_status"));
            assertEquals(0L, ((Number) current.get("cert_version")).longValue());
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
        LocalDateTime now = LocalDateTime.now(java.time.ZoneOffset.UTC);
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
        String organizerAdminRef = ref("acct");
        jdbcTemplate.update("""
                INSERT INTO user_account (
                    login_identifier, password_hash, account_status_code,
                    created_at, updated_at, account_ref
                ) VALUES (?, 'hash-not-secret', 'ACTIVE', ?, ?, ?)
                """, "case-it-owner-" + UUID.randomUUID(), now, now, organizerAdminRef);
        Long organizerAdminId = jdbcTemplate.queryForObject(
                "SELECT account_id FROM user_account WHERE account_ref=?", Long.class, organizerAdminRef);
        jdbcTemplate.update("""
                INSERT INTO account_role (account_id,role_id,effective_at,created_at)
                SELECT ?,role_id,?,? FROM business_role WHERE role_code='ORGANIZER_ADMIN'
                """, organizerAdminId, now.minusMinutes(1), now);
        jdbcTemplate.update("""
                INSERT INTO organizer_member (
                    member_ref,organizer_id,account_id,effective_at,is_current,version,
                    granted_by_account_id,created_at,updated_at
                ) VALUES (?,(SELECT organizer_id FROM organizer WHERE organizer_ref=?),?,?,TRUE,0,?,?,?)
                """, ref("mem"), organizerRef, organizerAdminId, now.minusMinutes(1), accountId, now, now);
        return new Fixture(accountId, accountRef, organizerRef);
    }

    private void insertCase(Fixture fixture, String caseRef, String status, boolean currentProcess) {
        jdbcTemplate.update("""
                INSERT INTO organizer_certification_case (
                    case_ref, organizer_id, case_kind, case_status,
                    is_current_process, submitted_by_account_id, submitted_at, version
                ) VALUES (?, (SELECT organizer_id FROM organizer WHERE organizer_ref=?), 'FIRST', ?, ?, ?, ?, 0)
                """, caseRef, fixture.organizerRef(), status, currentProcess,
                fixture.accountId(), LocalDateTime.now(java.time.ZoneOffset.UTC));
    }

    private String ref(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "");
    }

    private record Fixture(Long accountId, String accountRef, String organizerRef) {
    }
}
