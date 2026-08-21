package com.zcx.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.exception.BusinessException;
import com.zcx.domain.dto.merchant.AiAssistanceCorrectionRequestDTO;
import com.zcx.domain.dto.merchant.CertificationMaterialRequestDTO;
import com.zcx.domain.dto.merchant.CertificationRectificationRequestDTO;
import com.zcx.domain.dto.merchant.CertificationReviewRequestDTO;
import com.zcx.domain.dto.merchant.CertificationSubmissionRequestDTO;
import com.zcx.security.JwtService;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.merchant.MerchantCertificationService;
import com.zcx.service.merchant.MerchantRegistrationGovernanceService;
import com.zcx.service.file.CertificationFileService;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/** Slice 2 真实 MySQL 业务状态、HTTP 越权和人工最终裁决运行时验证。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Transactional
class Slice2RuntimeMySqlIT {

    private static final KeyPair KEY_PAIR = createKeyPair();

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MerchantCertificationService certificationService;

    @Autowired
    private MerchantRegistrationGovernanceService registrationGovernanceService;

    @Autowired
    private CertificationFileService certificationFileService;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        registry.add("security.jwt.enabled", () -> true);
        registry.add("security.jwt.issuer", () -> "slice2-runtime-issuer");
        registry.add("security.jwt.audience", () -> "slice2-runtime-audience");
        registry.add("security.jwt.key-id", () -> "slice2-runtime-kid");
        registry.add("security.jwt.private-key", () -> pem("PRIVATE KEY", KEY_PAIR.getPrivate().getEncoded()));
        registry.add("security.jwt.public-key", () -> pem("PUBLIC KEY", KEY_PAIR.getPublic().getEncoded()));
        registry.add("security.jwt.csrf-secret", () -> "slice2-runtime-csrf-secret-20260821-abcdefghijklmnopqrstuvwxyz");
    }

    @Test
    void subjectRecoveryKeepsQualificationEffectAndRequiresManualRecheck() {
        Fixture fixture = seedFixture();
        duty(fixture.reviewer().id(), fixture.subjectRef(), "SUBJECT_CERTIFICATION_REVIEW");

        review(principal(fixture.reviewer()), fixture.subjectRef(), 0L, "REJECTED", "主体事实已失效。", null, null,
                "subject-invalidate");

        assertEquals("REJECTED", scalar("SELECT current_effect_status_code FROM merchant_subject_certification WHERE subject_cert_ref=?", fixture.subjectRef()));
        assertEquals("APPROVED_VALID", scalar("SELECT current_effect_status_code FROM merchant_qualification_certification WHERE qualification_cert_ref=?", fixture.qualificationRef()));
        assertEquals("SUBJECT_INVALID_SUSPENDED", scalar("SELECT subject_applicability_gate_code FROM merchant_qualification_certification WHERE qualification_cert_ref=?", fixture.qualificationRef()));
        assertEquals(1, count("SELECT COUNT(*) FROM merchant_qualification_subject_gate_history WHERE qualification_certification_id=?", fixture.qualificationId()));
        assertEquals(0, count("SELECT COUNT(*) FROM merchant_qualification_certification_state_transition WHERE qualification_certification_id=? AND state_dimension_code='EFFECTIVENESS'", fixture.qualificationId()));

        CertificationSubmissionRequestDTO recovery = new CertificationSubmissionRequestDTO();
        recovery.setExpectedVersion(1L);
        recovery.setProcessKindCode("REAUTHENTICATION");
        recovery.setMaterials(materials(List.of("MAT-FS-001", "MAT-FS-002", "MAT-FS-003", "MAT-FS-004"),
                seedFiles(fixture.merchant().id(), 4)));
        String recoveredSubjectRef = certificationService.submitSubjectCertification(principal(fixture.merchant()),
                fixture.merchantRef(), recovery, "subject-recovery-submit").data().getSubmissionRef();
        duty(fixture.reviewer().id(), recoveredSubjectRef, "SUBJECT_CERTIFICATION_REVIEW");
        review(principal(fixture.reviewer()), recoveredSubjectRef, 0L, "APPROVED", "主体已恢复，待人工重检资质。", null, null,
                "subject-recovered");

        assertEquals("APPROVED_VALID", scalar("SELECT current_effect_status_code FROM merchant_subject_certification WHERE subject_cert_ref=?", recoveredSubjectRef));
        assertEquals("SUBJECT_RECHECK_REQUIRED", scalar("SELECT subject_applicability_gate_code FROM merchant_qualification_certification WHERE qualification_certification_id=?", fixture.qualificationId()));
        assertEquals("APPROVED_VALID", scalar("SELECT current_effect_status_code FROM merchant_qualification_certification WHERE qualification_certification_id=?", fixture.qualificationId()));
        assertEquals(2, count("SELECT COUNT(*) FROM merchant_qualification_subject_gate_history WHERE qualification_certification_id=?", fixture.qualificationId()));
        assertEquals(0, count("SELECT COUNT(*) FROM merchant_qualification_certification_state_transition WHERE qualification_certification_id=? AND state_dimension_code='EFFECTIVENESS'", fixture.qualificationId()));

        insertQualificationMinimumSummary(fixture);
        assertEquals(1, count("SELECT COUNT(*) FROM merchant_certification_material WHERE qualification_certification_id=? AND material_code='MAT-FQ-004'", fixture.qualificationId()));
        duty(fixture.reviewer().id(), fixture.qualificationRef(), "QUALIFICATION_SUBJECT_RECHECK");
        CertificationReviewRequestDTO manualRecheck = new CertificationReviewRequestDTO();
        manualRecheck.setExpectedVersion(2L);
        manualRecheck.setConclusionCode("APPROVED");
        manualRecheck.setReasonSummary("人工重检通过。");
        manualRecheck.setCorrectionScope("NOT_APPLICABLE:MAT-FQ-001,NOT_APPLICABLE:MAT-FQ-002,NOT_APPLICABLE:MAT-FQ-003");
        certificationService.reviewCertification(principal(fixture.reviewer()), fixture.qualificationRef(), manualRecheck,
                "qualification-manual-recheck");

        assertEquals("CLEAR", scalar("SELECT subject_applicability_gate_code FROM merchant_qualification_certification WHERE qualification_certification_id=?", fixture.qualificationId()));
        assertEquals("APPROVED_VALID", scalar("SELECT current_effect_status_code FROM merchant_qualification_certification WHERE qualification_certification_id=?", fixture.qualificationId()));
        assertEquals(3, count("SELECT COUNT(*) FROM merchant_qualification_subject_gate_history WHERE qualification_certification_id=?", fixture.qualificationId()));
        assertEquals(0, count("SELECT COUNT(*) FROM merchant_qualification_certification_state_transition WHERE qualification_certification_id=? AND state_dimension_code='EFFECTIVENESS'", fixture.qualificationId()));
    }

    @Test
    void normalUpdateCorrectionPreservesOldEffectAndOrigin() throws Exception {
        Fixture fixture = seedFixture();
        duty(fixture.reviewer().id(), fixture.qualificationRef(), "QUALIFICATION_CERTIFICATION_REVIEW");

        CertificationRectificationRequestDTO rectification = new CertificationRectificationRequestDTO();
        rectification.setExpectedVersion(0L);
        rectification.setReasonSummary("补充本轮材料。");
        rectification.setCorrectionScope("补充经营场所和食品安全材料。");
        rectification.setRectificationDueAt(LocalDateTime.now().plusHours(2));
        certificationService.requestRectification(principal(fixture.reviewer()), fixture.qualificationRef(), rectification, "rectification-request");

        assertEquals("CORRECTION_REQUIRED", scalar("SELECT process_status_code FROM merchant_qualification_certification WHERE qualification_certification_id=?", fixture.qualificationId()));
        assertEquals("CORRECTION", scalar("SELECT process_kind_code FROM merchant_qualification_certification WHERE qualification_certification_id=?", fixture.qualificationId()));
        assertEquals("NORMAL_UPDATE", scalar("SELECT origin_process_kind_code FROM merchant_qualification_certification WHERE qualification_certification_id=?", fixture.qualificationId()));
        assertEquals(1, count("SELECT COUNT(*) FROM merchant_certification_review WHERE qualification_certification_id=? AND conclusion_code='CORRECTION_REQUIRED'", fixture.qualificationId()));

        assertThrows(BusinessException.class, () -> {
            CertificationRectificationRequestDTO invalid = new CertificationRectificationRequestDTO();
            invalid.setExpectedVersion(1L);
            invalid.setReasonSummary("缺失截止时间。");
            invalid.setCorrectionScope("补正。");
            invalid.setRectificationDueAt(null);
            certificationService.requestRectification(principal(fixture.reviewer()), fixture.qualificationRef(), invalid, "rectification-missing-due");
        });

        List<String> objectRefs = seedFiles(fixture.merchant().id(), 4);
        CertificationSubmissionRequestDTO correction = new CertificationSubmissionRequestDTO();
        correction.setExpectedVersion(1L);
        correction.setProcessKindCode("CORRECTION");
        correction.setMaterials(materials(List.of("MAT-FQ-001", "MAT-FQ-002", "MAT-FQ-003", "MAT-FQ-004"), objectRefs));
        var submitted = certificationService.submitQualificationCertification(principal(fixture.merchant()), fixture.merchantRef(), correction,
                "qualification-correction-submit");
        String newQualificationRef = submitted.data().getSubmissionRef();
        duty(fixture.reviewer().id(), newQualificationRef, "QUALIFICATION_CERTIFICATION_REVIEW");
        review(principal(fixture.reviewer()), newQualificationRef, 0L, "REJECTED", "补正材料仍不满足本轮更新要求。", true, null,
                "qualification-correction-review");

        assertEquals("APPROVED_VALID", scalar("SELECT current_effect_status_code FROM merchant_qualification_certification WHERE qualification_cert_ref=?", newQualificationRef));
        assertEquals("CORRECTION", scalar("SELECT process_kind_code FROM merchant_qualification_certification WHERE qualification_cert_ref=?", newQualificationRef));
        assertEquals("NORMAL_UPDATE", scalar("SELECT origin_process_kind_code FROM merchant_qualification_certification WHERE qualification_cert_ref=?", newQualificationRef));
        assertEquals("CLOSED", scalar("SELECT process_status_code FROM merchant_qualification_certification WHERE qualification_cert_ref=?", newQualificationRef));
        assertEquals(4, count("SELECT COUNT(*) FROM merchant_certification_material WHERE qualification_certification_id=(SELECT qualification_certification_id FROM merchant_qualification_certification WHERE qualification_cert_ref=?)", newQualificationRef));
        assertEquals(4, count("SELECT COUNT(*) FROM merchant_certification_material_file_link l JOIN merchant_certification_material m ON m.merchant_material_id=l.merchant_material_id WHERE m.qualification_certification_id=(SELECT qualification_certification_id FROM merchant_qualification_certification WHERE qualification_cert_ref=?)", newQualificationRef));
        assertEquals(1, count("SELECT COUNT(*) FROM merchant_certification_review WHERE qualification_certification_id=(SELECT qualification_certification_id FROM merchant_qualification_certification WHERE qualification_cert_ref=?) AND conclusion_code='REJECTED'", newQualificationRef));
        assertEquals(0, count("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='correction_record'"));
    }

    @Test
    void aiStatesRemainHumanAndHttpScopeDeniesInternalAndCrossMerchantAccess() throws Exception {
        Fixture fixture = seedFixture();
        insertQualificationMaterial(fixture, "MAT-FQ-001");
        String aiCreateResponse = mockMvc.perform(post("/api/v1/certification-submissions/{submissionRef}/ai-tasks",
                        fixture.qualificationRef())
                        .header("Authorization", bearer(fixture.merchant()))
                        .header("Idempotency-Key", "merchant-ai-create-http")
                        .contentType("application/json")
                        .content("{\"taskTypeCode\":\"OCR_EXTRACTION\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.taskRef").exists())
                .andExpect(jsonPath("$.data.taskTypeCode").value("OCR_EXTRACTION"))
                .andExpect(jsonPath("$.data.taskStatusCode").doesNotExist())
                .andExpect(jsonPath("$.data.providerCode").doesNotExist())
                .andExpect(jsonPath("$.data.candidateResultJson").doesNotExist())
                .andExpect(jsonPath("$.data.confidence").doesNotExist())
                .andExpect(jsonPath("$.data.uncertaintySummary").doesNotExist())
                .andExpect(jsonPath("$.data.conflictSummary").doesNotExist())
                .andExpect(jsonPath("$.data.riskSummary").doesNotExist())
                .andExpect(jsonPath("$.data.failureReason").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String createdTaskRef = objectMapper.readTree(aiCreateResponse).path("data").path("taskRef").asText();
        duty(fixture.reviewer().id(), createdTaskRef, "AI_TASK_MANUAL_FOLLOW_UP");
        AiAssistanceCorrectionRequestDTO createdCorrection = new AiAssistanceCorrectionRequestDTO();
        createdCorrection.setExpectedVersion(0L);
        createdCorrection.setCorrectedResultJson("{\"source\":\"human\"}");
        createdCorrection.setCorrectionReason("人工保留原始结果并形成修正历史。");
        certificationService.correctAiAssistance(principal(fixture.reviewer()), createdTaskRef,
                createdCorrection, "merchant-ai-correction-http");
        assertEquals(2, count("SELECT COUNT(*) FROM ai_assistance_result WHERE ai_processing_task_id=(SELECT ai_processing_task_id FROM ai_processing_task WHERE task_ref=?)", createdTaskRef));
        assertEquals("LOCAL_UNVERIFIED_FALLBACK", scalar("SELECT provider_code FROM ai_assistance_result WHERE ai_processing_task_id=(SELECT ai_processing_task_id FROM ai_processing_task WHERE task_ref=?) ORDER BY ai_assistance_result_id LIMIT 1", createdTaskRef));
        assertEquals("HUMAN_CORRECTION", certificationService.readAiTask(principal(fixture.reviewer()), createdTaskRef).getProviderCode());
        String taskRef = ref("ai");
        insertAiTask(fixture, taskRef, "FAILED");
        duty(fixture.reviewer().id(), taskRef, "AI_TASK_MANUAL_FOLLOW_UP");

        assertNotNull(certificationService.readAiTask(principal(fixture.reviewer()), taskRef));
        assertThrows(BusinessException.class, () -> certificationService.readAiTask(principal(fixture.unassignedReviewer()), taskRef));
        assertThrows(BusinessException.class, () -> certificationService.readAiTask(principal(fixture.merchant()), taskRef));

        mockMvc.perform(get("/api/v1/ai-tasks/{taskRef}", taskRef).header("Authorization", bearer(fixture.merchant())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/ai-tasks/{taskRef}", taskRef).header("Authorization", bearer(fixture.unassignedReviewer())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/ai-tasks/{taskRef}", taskRef).header("Authorization", bearer(fixture.reviewer())))
                .andExpect(status().isOk());

        for (String state : List.of("FAILED", "LOW_CONFIDENCE", "CONFLICT")) {
            String ref = ref("ai");
            insertAiTask(fixture, ref, state);
            duty(fixture.reviewer().id(), ref, "AI_TASK_MANUAL_FOLLOW_UP");
            AiAssistanceCorrectionRequestDTO correction = new AiAssistanceCorrectionRequestDTO();
            correction.setExpectedVersion(0L);
            correction.setCorrectedResultJson("{\"state\":\"human\"}");
            correction.setCorrectionReason("人工接管。");
            certificationService.correctAiAssistance(principal(fixture.reviewer()), ref, correction, "ai-correction-" + state);
            assertEquals("CORRECTED", scalar("SELECT task_status_code FROM ai_processing_task WHERE task_ref=?", ref));
        }
        String succeededRef = ref("ai");
        insertAiTask(fixture, succeededRef, "EXTRACTION_SUCCEEDED");
        duty(fixture.reviewer().id(), succeededRef, "AI_TASK_MANUAL_FOLLOW_UP");
        AiAssistanceCorrectionRequestDTO invalidCorrection = new AiAssistanceCorrectionRequestDTO();
        invalidCorrection.setExpectedVersion(0L);
        invalidCorrection.setCorrectedResultJson("{}");
        invalidCorrection.setCorrectionReason("不应直接改写已成功状态。");
        assertThrows(BusinessException.class, () -> certificationService.correctAiAssistance(principal(fixture.reviewer()), succeededRef,
                invalidCorrection, "ai-correction-succeeded"));
        assertEquals("APPROVED_VALID", scalar("SELECT current_effect_status_code FROM merchant_subject_certification WHERE subject_certification_id=?", fixture.subjectId()));
    }

    @Test
    void profileCorrectionIsMerchantOnlyAndOwned() throws Exception {
        Fixture fixture = seedFixture();
        String body = objectMapper.writeValueAsString(Map.of("expectedVersion", 0, "correctionReason", "补充商户资料。"));
        mockMvc.perform(post("/api/v1/merchants/{merchantRef}/profile-correction-requests", fixture.merchantRef())
                        .header("Authorization", bearer(fixture.merchant()))
                        .header("Idempotency-Key", "profile-correction-merchant")
                        .contentType("application/json").content(body))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/merchants/{merchantRef}/profile-correction-requests", fixture.merchantRef())
                        .header("Authorization", bearer(fixture.reviewer()))
                        .header("Idempotency-Key", "profile-correction-reviewer")
                        .contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/merchants/{merchantRef}/profile-correction-requests", fixture.merchantRef())
                        .header("Authorization", bearer(fixture.unassignedReviewer()))
                        .header("Idempotency-Key", "profile-correction-reviewer-2")
                        .contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/merchants/{merchantRef}/profile-correction-requests", fixture.merchantRef())
                        .header("Authorization", bearer(fixture.platformAdmin()))
                        .header("Idempotency-Key", "profile-correction-admin")
                        .contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/merchants/{merchantRef}/profile-correction-requests", fixture.merchantRef())
                        .header("Authorization", bearer(fixture.organizerAdmin()))
                        .header("Idempotency-Key", "profile-correction-organizer")
                        .contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/merchants/{merchantRef}/profile-correction-requests", fixture.merchantRef())
                        .header("Authorization", bearer(fixture.otherMerchant()))
                        .header("Idempotency-Key", "profile-correction-other-merchant")
                        .contentType("application/json").content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    void platformAdminRegistrationGovernanceCompletesBeforeSubjectSubmission() {
        Fixture fixture = seedFixture();
        String governedMerchantRef = "mer_" + hex();
        insertMerchant(fixture.otherMerchant().id(), governedMerchantRef, "IN_PROGRESS");
        CertificationSubmissionRequestDTO blocked = new CertificationSubmissionRequestDTO();
        blocked.setProcessKindCode("FIRST");
        blocked.setMaterials(List.of());
        assertThrows(BusinessException.class, () -> certificationService.submitSubjectCertification(
                principal(fixture.otherMerchant()), governedMerchantRef, blocked, "registration-blocked"));

        registrationGovernanceService.markDuplicateIdentity(principal(fixture.platformAdmin()), governedMerchantRef,
                0L, "发现重复身份凭证。", "registration-duplicate");
        registrationGovernanceService.requireMerchantTypeReview(principal(fixture.platformAdmin()), governedMerchantRef,
                1L, "商户类型需要平台核对。", "registration-type");
        registrationGovernanceService.completeRegistration(principal(fixture.platformAdmin()), governedMerchantRef,
                2L, "平台管理员已核验注册完成。", "registration-complete");
        List<String> refs = seedFiles(fixture.otherMerchant().id(), 4);
        CertificationSubmissionRequestDTO allowed = new CertificationSubmissionRequestDTO();
        allowed.setProcessKindCode("FIRST");
        allowed.setMaterials(materials(List.of("MAT-FS-001", "MAT-FS-002", "MAT-FS-003", "MAT-FS-004"), refs));
        assertEquals("IN_REVIEW", certificationService.submitSubjectCertification(
                principal(fixture.otherMerchant()), governedMerchantRef, allowed, "registration-allowed")
                .data().getProcessStatusCode());
        registrationGovernanceService.markNotEstablished(principal(fixture.platformAdmin()), governedMerchantRef,
                3L, "注册本次未成立。", "registration-not-established");
        assertThrows(BusinessException.class, () -> certificationService.submitSubjectCertification(
                principal(fixture.otherMerchant()), governedMerchantRef, allowed, "registration-blocked-again"));
        assertEquals(4, count("SELECT COUNT(*) FROM merchant_registration_history WHERE merchant_id=(SELECT merchant_id FROM merchant WHERE merchant_ref=?)", governedMerchantRef));
    }

    @Test
    void qualificationBranchAndStructuredFieldAllowlistAreClosed() throws Exception {
        Fixture fixture = seedFixture();
        Fixture forgedApplicability = seedFixture();
        List<String> forgedRefs = seedFiles(forgedApplicability.merchant().id(), 1);
        Map<String, Object> forgedMaterial = Map.of(
                "materialCode", "MAT-FQ-004",
                "fileRefs", forgedRefs,
                "structuredFields", Map.of("FQ_MINIMUM_QUALIFICATION_SUMMARY", "人工确认的最小资质摘要"),
                "applicabilityCode", "NOT_APPLICABLE");
        mockMvc.perform(post("/api/v1/merchants/{merchantRef}/qualification-certifications/submissions",
                                forgedApplicability.merchantRef())
                        .header("Authorization", bearer(forgedApplicability.merchant()))
                        .header("Idempotency-Key", "qualification-forged-applicability")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "expectedVersion", 0,
                                "processKindCode", "NORMAL_UPDATE",
                                "materials", List.of(forgedMaterial)))))
                .andExpect(status().isAccepted());
        assertEquals(1, count(
                "SELECT COUNT(*) FROM merchant_certification_material material "
                        + "JOIN merchant_qualification_certification qualification "
                        + "ON qualification.qualification_certification_id=material.qualification_certification_id "
                        + "WHERE qualification.merchant_id=? AND material.material_code='MAT-FQ-004' "
                        + "AND material.applicability_code='REQUIRED'",
                forgedApplicability.merchantId()));

        List<String> firstRefs = seedFiles(fixture.merchant().id(), 2);
        CertificationSubmissionRequestDTO first = qualificationSubmission("NORMAL_UPDATE",
                List.of("MAT-FQ-004", "MAT-FQ-001"), firstRefs, null);
        assertNotNull(certificationService.submitQualificationCertification(principal(fixture.merchant()),
                fixture.merchantRef(), first, "fq-branch-001"));

        List<String> secondRefs = seedFiles(fixture.merchant().id(), 2);
        CertificationSubmissionRequestDTO second = qualificationSubmission("NORMAL_UPDATE",
                List.of("MAT-FQ-004", "MAT-FQ-002"), secondRefs, null);
        assertNotNull(certificationService.submitQualificationCertification(principal(fixture.merchant()),
                fixture.merchantRef(), second, "fq-branch-002"));

        List<String> noLicenseRefs = seedFiles(fixture.merchant().id(), 1);
        var noLicense = certificationService.submitQualificationCertification(principal(fixture.merchant()),
                fixture.merchantRef(), qualificationSubmission("NORMAL_UPDATE", List.of("MAT-FQ-004"), noLicenseRefs, null),
                "fq-no-license-submit");
        String noLicenseRef = noLicense.data().getSubmissionRef();
        duty(fixture.reviewer().id(), noLicenseRef, "QUALIFICATION_CERTIFICATION_REVIEW");
        CertificationReviewRequestDTO withoutEvidence = new CertificationReviewRequestDTO();
        withoutEvidence.setExpectedVersion(0L);
        withoutEvidence.setConclusionCode("APPROVED");
        withoutEvidence.setReasonSummary("无许可依据尚未形成。");
        assertThrows(BusinessException.class, () -> certificationService.reviewCertification(
                principal(fixture.reviewer()), noLicenseRef, withoutEvidence, "fq-no-license-without-evidence"));

        withoutEvidence.setCorrectionScope(
                "NOT_APPLICABLE:MAT-FQ-001,NOT_APPLICABLE:MAT-FQ-002,NOT_APPLICABLE:MAT-FQ-003");
        certificationService.reviewCertification(principal(fixture.reviewer()), noLicenseRef, withoutEvidence,
                "fq-no-license-with-evidence");
        Long noLicenseId = scalar("SELECT qualification_certification_id FROM merchant_qualification_certification WHERE qualification_cert_ref=?", noLicenseRef);
        assertEquals("APPROVED_VALID", scalar("SELECT current_effect_status_code FROM merchant_qualification_certification WHERE qualification_certification_id=?", noLicenseId));
        assertEquals(3, count("SELECT COUNT(*) FROM merchant_certification_material WHERE qualification_certification_id=? AND applicability_code='NOT_APPLICABLE' AND material_status_code='ACCEPTED'", noLicenseId));
        assertEquals(3, count("SELECT COUNT(*) FROM merchant_certification_material WHERE qualification_certification_id=? AND applicability_code='NOT_APPLICABLE' AND manually_confirmed_by_account_id IS NOT NULL AND manually_confirmed_at IS NOT NULL", noLicenseId));
        assertEquals(1, count("SELECT COUNT(*) FROM merchant_certification_review WHERE qualification_certification_id=? AND conclusion_code='APPROVED' AND reason_summary=? AND correction_scope=?", noLicenseId,
                "无许可依据尚未形成。", "NOT_APPLICABLE:MAT-FQ-001,NOT_APPLICABLE:MAT-FQ-002,NOT_APPLICABLE:MAT-FQ-003"));

        Fixture missingSummaryFixture = seedFixture();
        List<String> missingSummaryRefs = seedFiles(missingSummaryFixture.merchant().id(), 2);
        assertThrows(BusinessException.class, () -> certificationService.submitQualificationCertification(
                principal(missingSummaryFixture.merchant()), missingSummaryFixture.merchantRef(),
                qualificationSubmission("NORMAL_UPDATE", List.of("MAT-FQ-004", "MAT-FQ-001"), missingSummaryRefs,
                        "FQ_LICENSE_SUMMARY"), "fq-missing-minimum-summary"));

        List<String> invalidRefs = seedFiles(fixture.merchant().id(), 2);
        assertThrows(BusinessException.class, () -> certificationService.submitQualificationCertification(
                principal(fixture.merchant()), fixture.merchantRef(),
                qualificationSubmission("NORMAL_UPDATE", List.of("MAT-FQ-004", "MAT-FQ-001"), invalidRefs,
                        "FQ_ANYTHING"), "field-unregistered"));
    }

    @Test
    void correctionReviewKeepsProcessingCorrectionRequired() {
        Fixture fixture = seedFixture();
        duty(fixture.reviewer().id(), fixture.subjectRef(), "SUBJECT_CERTIFICATION_REVIEW");
        CertificationReviewRequestDTO request = new CertificationReviewRequestDTO();
        request.setExpectedVersion(0L);
        request.setConclusionCode("CORRECTION_REQUIRED");
        request.setReasonSummary("补正范围和截止时间已由审核人形成。");
        request.setCorrectionScope("补充主体材料。");
        request.setRectificationDueAt(LocalDateTime.now().plusHours(2));
        certificationService.reviewCertification(principal(fixture.reviewer()), fixture.subjectRef(), request,
                "review-correction-required");
        assertEquals("CORRECTION_REQUIRED", scalar(
                "SELECT process_status_code FROM merchant_subject_certification WHERE subject_certification_id=?",
                fixture.subjectId()));
        assertEquals("APPROVED_VALID", scalar(
                "SELECT current_effect_status_code FROM merchant_subject_certification WHERE subject_certification_id=?",
                fixture.subjectId()));
        assertEquals(0, count(
                "SELECT COUNT(*) FROM merchant_subject_certification_state_transition WHERE subject_certification_id=? AND to_state_code='CLOSED'",
                fixture.subjectId()));
    }

    @Test
    void firstAndReauthenticationCorrectionKeepOriginSemantics() {
        Fixture first = seedFixture();
        duty(first.reviewer().id(), first.subjectRef(), "SUBJECT_CERTIFICATION_REVIEW");
        reviewCorrection(first, first.subjectRef(), 0L, "首次主体材料需要补正。", "first-correction");
        assertEquals("CORRECTION", scalar("SELECT process_kind_code FROM merchant_subject_certification WHERE subject_certification_id=?", first.subjectId()));
        assertEquals("FIRST", scalar("SELECT origin_process_kind_code FROM merchant_subject_certification WHERE subject_certification_id=?", first.subjectId()));

        CertificationSubmissionRequestDTO firstCorrection = new CertificationSubmissionRequestDTO();
        firstCorrection.setExpectedVersion(1L);
        firstCorrection.setProcessKindCode("CORRECTION");
        firstCorrection.setMaterials(materials(List.of("MAT-FS-001", "MAT-FS-002", "MAT-FS-003", "MAT-FS-004"),
                seedFiles(first.merchant().id(), 4)));
        String firstCorrectionRef = certificationService.submitSubjectCertification(principal(first.merchant()),
                first.merchantRef(), firstCorrection, "first-correction-submit").data().getSubmissionRef();
        duty(first.reviewer().id(), firstCorrectionRef, "SUBJECT_CERTIFICATION_REVIEW");
        review(principal(first.reviewer()), firstCorrectionRef, 0L, "REJECTED", "首次补正后仍不通过。", null, null,
                "first-correction-reject");
        assertEquals("REJECTED", scalar("SELECT current_effect_status_code FROM merchant_subject_certification WHERE subject_cert_ref=?", firstCorrectionRef));
        assertEquals("FIRST", scalar("SELECT origin_process_kind_code FROM merchant_subject_certification WHERE subject_cert_ref=?", firstCorrectionRef));

        Fixture reauthentication = seedFixture();
        jdbcTemplate.update("UPDATE merchant_qualification_certification SET process_kind_code='REAUTHENTICATION', current_effect_status_code='INVALIDATED', invalidation_reason_code='EXPIRED' WHERE qualification_certification_id=?",
                reauthentication.qualificationId());
        duty(reauthentication.reviewer().id(), reauthentication.qualificationRef(), "QUALIFICATION_CERTIFICATION_REVIEW");
        reviewCorrection(reauthentication, reauthentication.qualificationRef(), 0L, "重新认证材料需要补正。", "reauth-correction");
        assertEquals("CORRECTION", scalar("SELECT process_kind_code FROM merchant_qualification_certification WHERE qualification_certification_id=?", reauthentication.qualificationId()));
        assertEquals("REAUTHENTICATION", scalar("SELECT origin_process_kind_code FROM merchant_qualification_certification WHERE qualification_certification_id=?", reauthentication.qualificationId()));

        CertificationSubmissionRequestDTO reauthCorrection = new CertificationSubmissionRequestDTO();
        reauthCorrection.setExpectedVersion(1L);
        reauthCorrection.setProcessKindCode("CORRECTION");
        reauthCorrection.setMaterials(materials(List.of("MAT-FQ-001", "MAT-FQ-002", "MAT-FQ-003", "MAT-FQ-004"),
                seedFiles(reauthentication.merchant().id(), 4)));
        String reauthCorrectionRef = certificationService.submitQualificationCertification(principal(reauthentication.merchant()),
                reauthentication.merchantRef(), reauthCorrection, "reauth-correction-submit").data().getSubmissionRef();
        duty(reauthentication.reviewer().id(), reauthCorrectionRef, "QUALIFICATION_CERTIFICATION_REVIEW");
        review(principal(reauthentication.reviewer()), reauthCorrectionRef, 0L, "REJECTED", "重新认证补正后仍不通过。", null, null,
                "reauth-correction-reject");
        assertEquals("INVALIDATED", scalar("SELECT current_effect_status_code FROM merchant_qualification_certification WHERE qualification_cert_ref=?", reauthCorrectionRef));
        assertEquals("REAUTHENTICATION", scalar("SELECT origin_process_kind_code FROM merchant_qualification_certification WHERE qualification_cert_ref=?", reauthCorrectionRef));
    }

    @Test
    void closedCertificationIsFinalAndNewProcessKindsRemainAvailable() {
        Fixture approved = seedFixture();
        duty(approved.reviewer().id(), approved.qualificationRef(), "QUALIFICATION_CERTIFICATION_REVIEW");
        review(principal(approved.reviewer()), approved.qualificationRef(), 0L, "REJECTED", "本轮认证不通过但旧依据仍有效。", true, null,
                "closed-approved");
        CertificationReviewRequestDTO repeatedReview = new CertificationReviewRequestDTO();
        repeatedReview.setExpectedVersion(1L);
        repeatedReview.setConclusionCode("REJECTED");
        repeatedReview.setReasonSummary("不得覆盖已关闭结论。");
        BusinessException reviewException = assertThrows(BusinessException.class, () -> certificationService.reviewCertification(
                principal(approved.reviewer()), approved.qualificationRef(), repeatedReview, "closed-repeated-review"));
        assertEquals("CERTIFICATION_CASE_ALREADY_IN_REVIEW", reviewException.getErrorCode().name());

        CertificationRectificationRequestDTO closedRectification = new CertificationRectificationRequestDTO();
        closedRectification.setExpectedVersion(1L);
        closedRectification.setReasonSummary("不得重新开启已关闭案件。");
        closedRectification.setCorrectionScope("不应被接受。");
        closedRectification.setRectificationDueAt(LocalDateTime.now().plusHours(2));
        BusinessException rectificationException = assertThrows(BusinessException.class, () -> certificationService.requestRectification(
                principal(approved.reviewer()), approved.qualificationRef(), closedRectification, "closed-rectification"));
        assertEquals("CERTIFICATION_CASE_ALREADY_IN_REVIEW", rectificationException.getErrorCode().name());

        CertificationSubmissionRequestDTO normalUpdate = new CertificationSubmissionRequestDTO();
        normalUpdate.setExpectedVersion(1L);
        normalUpdate.setProcessKindCode("NORMAL_UPDATE");
        normalUpdate.setMaterials(materials(List.of("MAT-FQ-001", "MAT-FQ-002", "MAT-FQ-003", "MAT-FQ-004"),
                seedFiles(approved.merchant().id(), 4)));
        assertNotNull(certificationService.submitQualificationCertification(principal(approved.merchant()), approved.merchantRef(),
                normalUpdate, "closed-normal-update"));

        Fixture invalidated = seedFixture();
        duty(invalidated.reviewer().id(), invalidated.qualificationRef(), "QUALIFICATION_CERTIFICATION_REVIEW");
        review(principal(invalidated.reviewer()), invalidated.qualificationRef(), 0L, "REJECTED", "旧依据已经失效。", false, "EXPIRED",
                "closed-rejected");
        CertificationSubmissionRequestDTO reauthentication = new CertificationSubmissionRequestDTO();
        reauthentication.setExpectedVersion(1L);
        reauthentication.setProcessKindCode("REAUTHENTICATION");
        reauthentication.setMaterials(materials(List.of("MAT-FQ-001", "MAT-FQ-002", "MAT-FQ-003", "MAT-FQ-004"),
                seedFiles(invalidated.merchant().id(), 4)));
        assertNotNull(certificationService.submitQualificationCertification(principal(invalidated.merchant()), invalidated.merchantRef(),
                reauthentication, "closed-reauthentication"));
    }

    @Test
    void staleSubjectRecheckCannotRestoreQualificationAfterReinvalidatedSubject() {
        Fixture fixture = seedFixture();
        duty(fixture.reviewer().id(), fixture.subjectRef(), "SUBJECT_CERTIFICATION_REVIEW");
        review(principal(fixture.reviewer()), fixture.subjectRef(), 0L, "REJECTED", "主体首次失效。", null, null,
                "stale-subject-reject-1");
        CertificationSubmissionRequestDTO recovery = new CertificationSubmissionRequestDTO();
        recovery.setExpectedVersion(1L);
        recovery.setProcessKindCode("REAUTHENTICATION");
        recovery.setMaterials(materials(List.of("MAT-FS-001", "MAT-FS-002", "MAT-FS-003", "MAT-FS-004"),
                seedFiles(fixture.merchant().id(), 4)));
        String recoveredSubjectRef = certificationService.submitSubjectCertification(principal(fixture.merchant()),
                fixture.merchantRef(), recovery, "stale-subject-recovery-submit").data().getSubmissionRef();
        duty(fixture.reviewer().id(), recoveredSubjectRef, "SUBJECT_CERTIFICATION_REVIEW");
        review(principal(fixture.reviewer()), recoveredSubjectRef, 0L, "APPROVED", "主体恢复。", null, null,
                "stale-subject-recover");

        CertificationSubmissionRequestDTO reinvalidated = new CertificationSubmissionRequestDTO();
        reinvalidated.setExpectedVersion(1L);
        reinvalidated.setProcessKindCode("NORMAL_UPDATE");
        reinvalidated.setMaterials(materials(List.of("MAT-FS-001", "MAT-FS-002", "MAT-FS-003", "MAT-FS-004"),
                seedFiles(fixture.merchant().id(), 4)));
        String reinvalidatedSubjectRef = certificationService.submitSubjectCertification(principal(fixture.merchant()),
                fixture.merchantRef(), reinvalidated, "stale-subject-reinvalidated-submit").data().getSubmissionRef();
        duty(fixture.reviewer().id(), reinvalidatedSubjectRef, "SUBJECT_CERTIFICATION_REVIEW");
        review(principal(fixture.reviewer()), reinvalidatedSubjectRef, 0L, "REJECTED", "主体再次失效。", false, "EXPIRED",
                "stale-subject-reject-2");
        duty(fixture.reviewer().id(), fixture.qualificationRef(), "QUALIFICATION_SUBJECT_RECHECK");
        assertThrows(BusinessException.class, () -> review(principal(fixture.reviewer()), fixture.qualificationRef(),
                3L, "APPROVED", "使用过期重检待办。", null, null, "stale-subject-approve"));
        assertEquals("SUBJECT_INVALID_SUSPENDED", scalar(
                "SELECT subject_applicability_gate_code FROM merchant_qualification_certification WHERE qualification_certification_id=?",
                fixture.qualificationId()));
        assertEquals("APPROVED_VALID", scalar(
                "SELECT current_effect_status_code FROM merchant_qualification_certification WHERE qualification_certification_id=?",
                fixture.qualificationId()));
    }

    @Test
    void certificationFileBindingRequiresMerchantOwnership() {
        Fixture fixture = seedFixture();
        String objectRef = seedFiles(fixture.merchant().id(), 1).get(0);
        Long materialId = insertSubjectMaterial(fixture);
        certificationFileService.bindExistingFiles(materialId, fixture.merchant().id(), List.of(objectRef));
        assertEquals(1, count("SELECT COUNT(*) FROM merchant_certification_material_file_link WHERE merchant_material_id=?",
                materialId));
        assertThrows(BusinessException.class, () -> certificationFileService.bindExistingFiles(materialId,
                fixture.otherMerchant().id(), List.of(objectRef)));
        assertThrows(BusinessException.class, () -> certificationFileService.bindExistingFiles(materialId,
                fixture.merchant().id(), List.of("obj_" + hex())));
        String unboundRef = seedUnboundFile(fixture.merchant().id());
        assertThrows(BusinessException.class, () -> certificationFileService.bindExistingFiles(materialId,
                fixture.merchant().id(), List.of(unboundRef)));
    }

    @Test
    void foodStallQualificationApprovalConfirmsOnlyCurrentVqMaterials() {
        Fixture fixture = seedStallFixture();
        CertificationSubmissionRequestDTO request = qualificationSubmission(
                "FIRST", List.of("MAT-VQ-001", "MAT-VQ-002", "MAT-VQ-003"),
                seedFiles(fixture.merchant().id(), 3), null);
        String submissionRef = certificationService.submitQualificationCertification(
                principal(fixture.merchant()), fixture.merchantRef(), request, "stall-qualification-submit")
                .data().getSubmissionRef();
        duty(fixture.reviewer().id(), submissionRef, "QUALIFICATION_CERTIFICATION_REVIEW");
        review(principal(fixture.reviewer()), submissionRef, 0L, "APPROVED", "摊位资质材料人工确认通过。",
                null, null, "stall-qualification-approve");

        assertEquals("APPROVED_VALID", scalar(
                "SELECT current_effect_status_code FROM merchant_qualification_certification WHERE qualification_cert_ref=?",
                submissionRef));
        assertEquals("CLEAR", scalar(
                "SELECT subject_applicability_gate_code FROM merchant_qualification_certification WHERE qualification_cert_ref=?",
                submissionRef));
        assertEquals(3, count("SELECT COUNT(*) FROM merchant_certification_material m "
                + "WHERE m.qualification_certification_id=(SELECT qualification_certification_id "
                + "FROM merchant_qualification_certification WHERE qualification_cert_ref=?) "
                + "AND m.material_status_code='ACCEPTED' AND m.manually_confirmed_at IS NOT NULL "
                + "AND m.manually_confirmed_by_account_id IS NOT NULL", submissionRef));
    }

    @Test
    void foodStallQualificationRejectsMissingVqAndSubstituteMaterials() {
        Fixture missing = seedStallFixture();
        CertificationSubmissionRequestDTO missingOne = qualificationSubmission(
                "FIRST", List.of("MAT-VQ-001", "MAT-VQ-002"), seedFiles(missing.merchant().id(), 2), null);
        assertThrows(BusinessException.class, () -> certificationService.submitQualificationCertification(
                principal(missing.merchant()), missing.merchantRef(), missingOne, "stall-missing-vq"));

        Fixture fixedSubstitution = seedStallFixture();
        CertificationSubmissionRequestDTO fixed = qualificationSubmission(
                "FIRST", List.of("MAT-VQ-001", "MAT-VQ-002", "MAT-FQ-004"),
                seedFiles(fixedSubstitution.merchant().id(), 3), null);
        assertThrows(BusinessException.class, () -> certificationService.submitQualificationCertification(
                principal(fixedSubstitution.merchant()), fixedSubstitution.merchantRef(), fixed, "stall-fq-substitution"));

        Fixture activitySubstitution = seedStallFixture();
        CertificationSubmissionRequestDTO activity = qualificationSubmission(
                "FIRST", List.of("MAT-VQ-001", "MAT-VQ-002", "MAT-ACT-001"),
                seedFiles(activitySubstitution.merchant().id(), 3), null);
        assertThrows(BusinessException.class, () -> certificationService.submitQualificationCertification(
                principal(activitySubstitution.merchant()), activitySubstitution.merchantRef(), activity,
                "stall-act-substitution"));
    }

    @Test
    void originProcessDatabaseConstraintAllowsOnlyNonCorrectionOrigins() {
        Fixture fixture = seedFixture();
        for (String origin : new String[]{"FIRST", "NORMAL_UPDATE", "REAUTHENTICATION", null}) {
            jdbcTemplate.update("UPDATE merchant_subject_certification SET origin_process_kind_code=? WHERE subject_certification_id=?",
                    origin, fixture.subjectId());
            jdbcTemplate.update("UPDATE merchant_qualification_certification SET origin_process_kind_code=? WHERE qualification_certification_id=?",
                    origin, fixture.qualificationId());
        }
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE merchant_subject_certification SET origin_process_kind_code='CORRECTION' WHERE subject_certification_id=?",
                fixture.subjectId()));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE merchant_qualification_certification SET origin_process_kind_code='UNKNOWN' WHERE qualification_certification_id=?",
                fixture.qualificationId()));
    }

    private Fixture seedFixture() {
        return seedFixture("FIXED_FOOD_MERCHANT");
    }

    private Fixture seedStallFixture() {
        Fixture fixture = seedFixture("FOOD_STALL");
        jdbcTemplate.update("UPDATE merchant_qualification_certification SET current_marker=0, process_status_code='CLOSED' WHERE qualification_certification_id=?",
                fixture.qualificationId());
        jdbcTemplate.update("DELETE FROM merchant_qualification_certification WHERE qualification_certification_id=?",
                fixture.qualificationId());
        return fixture;
    }

    private Fixture seedFixture(String merchantTypeCode) {
        String merchantHex = hex();
        Account merchant = account("merchant", "FOOD_MERCHANT");
        Account otherMerchant = account("other-merchant", "FOOD_MERCHANT");
        Account reviewer = account("reviewer", "PLATFORM_CERT_REVIEWER");
        Account unassignedReviewer = account("unassigned-reviewer", "PLATFORM_CERT_REVIEWER");
        Account platformAdmin = account("platform-admin", "PLATFORM_ADMIN");
        Account organizerAdmin = account("organizer-admin", "ORGANIZER_ADMIN");
        String merchantRef = "mer_" + merchantHex;
        String subjectRef = "scert_" + merchantHex;
        String qualificationRef = "qcert_" + merchantHex;
        LocalDateTime now = LocalDateTime.now().minusMinutes(1);
        jdbcTemplate.update("INSERT INTO merchant (merchant_ref,account_id,merchant_type_code,registration_identity_summary,registration_identity_fingerprint,registration_status_code,created_at,updated_at,version) VALUES (?,?,?,?,?,?,?, ?,0)",
                merchantRef, merchant.id(), merchantTypeCode, "Slice 2 runtime merchant", "a".repeat(64), "REGISTRATION_COMPLETED", now, now);
        Long merchantId = scalar("SELECT merchant_id FROM merchant WHERE merchant_ref=?", merchantRef);
        jdbcTemplate.update("INSERT INTO merchant_subject_certification (subject_cert_ref,merchant_id,certification_version,current_marker,current_effect_status_code,process_kind_code,process_status_code,created_at,updated_at,version) VALUES (?,?,1,1,'APPROVED_VALID','FIRST','IN_REVIEW',?,?,0)", subjectRef, merchantId, now, now);
        Long subjectId = scalar("SELECT subject_certification_id FROM merchant_subject_certification WHERE subject_cert_ref=?", subjectRef);
        jdbcTemplate.update("INSERT INTO merchant_qualification_certification (qualification_cert_ref,merchant_id,certification_version,current_marker,current_effect_status_code,process_kind_code,process_status_code,subject_applicability_gate_code,created_at,updated_at,version) VALUES (?,?,1,1,'APPROVED_VALID','NORMAL_UPDATE','IN_REVIEW','CLEAR',?,?,0)", qualificationRef, merchantId, now, now);
        Long qualificationId = scalar("SELECT qualification_certification_id FROM merchant_qualification_certification WHERE qualification_cert_ref=?", qualificationRef);
        return new Fixture(merchant, otherMerchant, reviewer, unassignedReviewer, platformAdmin, organizerAdmin,
                merchantRef, merchantId, subjectRef, subjectId, qualificationRef, qualificationId);
    }

    private Account account(String name, String roleCode) {
        String ref = "acct_" + hex();
        LocalDateTime now = LocalDateTime.now().minusMinutes(1);
        jdbcTemplate.update("INSERT INTO user_account (account_ref,login_identifier,password_hash,account_status_code,created_at,updated_at) VALUES (?,?,?,?,?,?)",
                ref, "slice2_" + hex(), passwordEncoder.encode("not-used"), "ACTIVE", now, now);
        Long id = scalar("SELECT account_id FROM user_account WHERE account_ref=?", ref);
        Long roleId = scalar("SELECT role_id FROM business_role WHERE role_code=?", roleCode);
        jdbcTemplate.update("INSERT INTO account_role (account_id,role_id,effective_at,created_at) VALUES (?,?,?,?)", id, roleId, now, now);
        String familyRef = "fam_" + hex();
        jdbcTemplate.update("INSERT INTO auth_refresh_token (token_jti,token_family_ref,token_hash,account_id,issued_at,expires_at,version,created_at,updated_at) VALUES (?,?,?,?,?,?,0,?,?)",
                "jti_" + hex(), familyRef, hex() + hex(), id, now, now.plusDays(1), now, now);
        return new Account(id, ref, familyRef);
    }

    private void duty(Long accountId, String resourceRef, String type) {
        LocalDateTime now = LocalDateTime.now();
        if (count("SELECT COUNT(*) FROM todo_item WHERE assignee_account_id=? AND todo_type_code=? AND source_event_key=?",
                accountId, type, "MERCHANT_CERTIFICATION:" + type + ":" + resourceRef) > 0) {
            return;
        }
        jdbcTemplate.update("INSERT INTO todo_item (todo_ref,assignee_account_id,organizer_id,market_id,source_event_key,todo_type_code,todo_state_code,title,summary,due_at,acknowledged_at,completed_at,completed_by_account_id,created_at,updated_at,version) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,0)",
                "todo_" + hex(), accountId, null, null, "MERCHANT_CERTIFICATION:" + type + ":" + resourceRef,
                type, "PENDING", "Slice 2 duty", "Slice 2 runtime duty", null, null, null, null, now, now);
    }

    private void insertAiTask(Fixture fixture, String taskRef, String state) {
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("INSERT INTO ai_processing_task (task_ref,subject_certification_id,qualification_certification_id,certification_version,task_type_code,task_status_code,created_by_account_id,started_at,completed_at,failure_reason,created_at,updated_at,version) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,0)",
                taskRef, fixture.subjectId(), null, 1L, "OCR_EXTRACTION", state, fixture.merchant().id(), now, now,
                "runtime test", now, now);
    }

    private void insertQualificationMaterial(Fixture fixture, String materialCode) {
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("INSERT INTO merchant_certification_material (material_ref,qualification_certification_id,material_code,material_version,applicability_code,material_status_code,submitted_by_account_id,submitted_at,created_at,updated_at,version) VALUES (?,?,?,1,'REQUIRED','SUBMITTED',?,?,?, ?,0)",
                "mat_" + hex(), fixture.qualificationId(), materialCode, fixture.merchant().id(), now, now, now);
    }

    private void insertQualificationMinimumSummary(Fixture fixture) {
        LocalDateTime now = LocalDateTime.now();
        String materialRef = "mat_" + hex();
        jdbcTemplate.update("INSERT INTO merchant_certification_material (material_ref,qualification_certification_id,material_code,material_version,applicability_code,material_status_code,submitted_by_account_id,submitted_at,created_at,updated_at,version) VALUES (?,?, 'MAT-FQ-004',1,'REQUIRED','SUBMITTED',?,?,?, ?,0)",
                materialRef, fixture.qualificationId(), fixture.merchant().id(), now, now, now);
        Long materialId = scalar("SELECT merchant_material_id FROM merchant_certification_material WHERE material_ref=?", materialRef);
        jdbcTemplate.update("INSERT INTO merchant_material_structured_field (merchant_material_id,field_code,field_value_summary,field_value_sha256,manually_confirmed,created_at,updated_at) VALUES (?,?,?,NULL,0,?,?)",
                materialId, "FQ_MINIMUM_QUALIFICATION_SUMMARY", "人工确认的最小资质摘要", now, now);
    }

    private Long insertSubjectMaterial(Fixture fixture) {
        LocalDateTime now = LocalDateTime.now();
        String ref = "mat_" + hex();
        jdbcTemplate.update("INSERT INTO merchant_certification_material (material_ref,subject_certification_id,material_code,material_version,applicability_code,material_status_code,submitted_by_account_id,submitted_at,created_at,updated_at,version) VALUES (?,?,?,1,'REQUIRED','SUBMITTED',?,?,?, ?,0)",
                ref, fixture.subjectId(), "MAT-FS-001", fixture.merchant().id(), now, now, now);
        return scalar("SELECT merchant_material_id FROM merchant_certification_material WHERE material_ref=?", ref);
    }

    private CertificationSubmissionRequestDTO qualificationSubmission(String processKind, List<String> codes,
                                                                       List<String> refs, String fieldCode) {
        CertificationSubmissionRequestDTO request = new CertificationSubmissionRequestDTO();
        request.setExpectedVersion(0L);
        request.setProcessKindCode(processKind);
        request.setMaterials(materials(codes, refs));
        if (fieldCode != null) {
            request.getMaterials().stream().filter(item -> "MAT-FQ-004".equals(item.getMaterialCode())).findFirst()
                    .ifPresent(item -> item.setStructuredFields(Map.of(fieldCode, "value")));
        }
        return request;
    }

    private void insertMerchant(Long accountId, String merchantRef, String status) {
        LocalDateTime now = LocalDateTime.now().minusMinutes(1);
        jdbcTemplate.update("INSERT INTO merchant (merchant_ref,account_id,merchant_type_code,registration_identity_summary,registration_identity_fingerprint,registration_status_code,created_at,updated_at,version) VALUES (?,?,?,?,?,?,?, ?,0)",
                merchantRef, accountId, "FIXED_FOOD_MERCHANT", "governance merchant", "b".repeat(64), status, now, now);
    }

    private List<String> seedFiles(Long ownerAccountId, int count) {
        List<String> refs = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < count; i++) {
            String ref = "obj_" + hex();
            refs.add(ref);
              jdbcTemplate.update("INSERT INTO file_metadata (owner_account_id,object_ref,object_key,object_mime,object_size_bytes,object_sha256,lifecycle_status_code,created_at,updated_at,version) VALUES (?,?,?,?,?,?,'ACCESSIBLE',?,?,0)",
                      ownerAccountId, ref, "slice2/runtime/" + ref + ".pdf", "application/pdf", 10L,
                      hex() + hex(), now, now);
        }
          return refs;
      }

      private String seedUnboundFile(Long ownerAccountId) {
          String ref = "obj_" + hex();
          LocalDateTime now = LocalDateTime.now();
          jdbcTemplate.update("INSERT INTO file_metadata (owner_account_id,object_ref,object_key,object_mime,object_size_bytes,object_sha256,lifecycle_status_code,created_at,updated_at,version) VALUES (?,?,?,?,?,?,'UNBOUND',?,?,0)",
                  ownerAccountId, ref, "slice2/runtime/" + ref + ".pdf", "application/pdf", 10L,
                  hex() + hex(), now, now);
          return ref;
      }

    private List<CertificationMaterialRequestDTO> materials(List<String> codes, List<String> refs) {
        List<CertificationMaterialRequestDTO> result = new ArrayList<>();
        for (int i = 0; i < codes.size(); i++) {
            CertificationMaterialRequestDTO item = new CertificationMaterialRequestDTO();
            item.setMaterialCode(codes.get(i));
            item.setFileRefs(List.of(refs.get(i)));
            if ("MAT-FQ-004".equals(codes.get(i))) {
                item.setStructuredFields(Map.of("FQ_MINIMUM_QUALIFICATION_SUMMARY", "人工确认的最小资质摘要"));
            }
            result.add(item);
        }
        return result;
    }

    private void review(SecurityPrincipal principal, String submissionRef, Long expectedVersion, String conclusion,
                        String reason, Boolean oldBasis, String invalidation, String key) {
        CertificationReviewRequestDTO request = new CertificationReviewRequestDTO();
        request.setExpectedVersion(expectedVersion);
        request.setConclusionCode(conclusion);
        request.setReasonSummary(reason);
        request.setExistingBasisStillValid(oldBasis);
        request.setInvalidationReasonCode(invalidation);
        certificationService.reviewCertification(principal, submissionRef, request, key);
    }

    private void reviewCorrection(Fixture fixture, String submissionRef, Long expectedVersion, String reason, String key) {
        CertificationReviewRequestDTO request = new CertificationReviewRequestDTO();
        request.setExpectedVersion(expectedVersion);
        request.setConclusionCode("CORRECTION_REQUIRED");
        request.setReasonSummary(reason);
        request.setCorrectionScope("补正当前认证材料。");
        request.setRectificationDueAt(LocalDateTime.now().plusHours(2));
        certificationService.reviewCertification(principal(fixture.reviewer()), submissionRef, request, key);
    }

    private SecurityPrincipal principal(Account account) {
        return new SecurityPrincipal(account.id(), account.ref(), account.familyRef());
    }

    private String bearer(Account account) {
        return "Bearer " + jwtService.issueAccess(account.ref(), account.familyRef(), Instant.now()).value();
    }

    private int count(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Integer.class, args);
    }

    private <T> T scalar(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, (rs, rowNum) -> (T) rs.getObject(1), args);
    }

    private String ref(String prefix) {
        return prefix + "_" + hex();
    }

    private String hex() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static KeyPair createKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String pem(String label, byte[] bytes) {
        String encoded = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(bytes);
        return "-----BEGIN " + label + "-----\n" + encoded + "\n-----END " + label + "-----";
    }

    private record Account(Long id, String ref, String familyRef) {
    }

    private record Fixture(Account merchant, Account otherMerchant, Account reviewer, Account unassignedReviewer,
                            Account platformAdmin, Account organizerAdmin, String merchantRef, Long merchantId,
                            String subjectRef, Long subjectId, String qualificationRef, Long qualificationId) {
    }
}
