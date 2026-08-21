package com.zcx.service.merchant.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.common.web.RequestIdContext;
import com.zcx.domain.dto.merchant.AiAssistanceCorrectionRequestDTO;
import com.zcx.domain.dto.merchant.AiTaskCreateRequestDTO;
import com.zcx.domain.dto.merchant.CertificationMaterialRequestDTO;
import com.zcx.domain.dto.merchant.CertificationRectificationRequestDTO;
import com.zcx.domain.dto.merchant.CertificationReviewRequestDTO;
import com.zcx.domain.dto.merchant.CertificationSubmissionRequestDTO;
import com.zcx.domain.dto.merchant.MerchantRegistrationRequestDTO;
import com.zcx.domain.dto.merchant.ProfileCorrectionRequestDTO;
import com.zcx.domain.entity.merchant.AiAssistanceResultEntity;
import com.zcx.domain.entity.merchant.AiTaskInputEntity;
import com.zcx.domain.entity.merchant.AiProcessingTaskEntity;
import com.zcx.domain.entity.merchant.CertificationMaterialEntity;
import com.zcx.domain.entity.merchant.CertificationReviewEntity;
import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.domain.entity.merchant.MerchantRegistrationHistoryEntity;
import com.zcx.domain.entity.merchant.QualificationCertificationEntity;
import com.zcx.domain.entity.merchant.QualificationCertificationStateTransitionEntity;
import com.zcx.domain.entity.merchant.QualificationSubjectGateHistoryEntity;
import com.zcx.domain.entity.merchant.SubjectCertificationEntity;
import com.zcx.domain.entity.merchant.SubjectCertificationStateTransitionEntity;
import com.zcx.domain.entity.merchant.MaterialStructuredFieldEntity;
import com.zcx.domain.vo.merchant.MerchantCertificationViews;
import com.zcx.mapper.merchant.AiAssistanceResultMapper;
import com.zcx.mapper.merchant.AiProcessingTaskMapper;
import com.zcx.mapper.merchant.AiTaskInputMapper;
import com.zcx.mapper.merchant.CertificationMaterialMapper;
import com.zcx.mapper.merchant.CertificationReviewMapper;
import com.zcx.mapper.merchant.MaterialStructuredFieldMapper;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.mapper.merchant.MerchantMapper;
import com.zcx.mapper.merchant.MerchantRegistrationHistoryMapper;
import com.zcx.mapper.merchant.QualificationCertificationMapper;
import com.zcx.mapper.merchant.QualificationCertificationStateTransitionMapper;
import com.zcx.mapper.merchant.QualificationSubjectGateHistoryMapper;
import com.zcx.mapper.merchant.SubjectCertificationMapper;
import com.zcx.mapper.merchant.SubjectCertificationStateTransitionMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.file.CertificationFileService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.merchant.MerchantCertificationService;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@Lazy
public class MerchantCertificationServiceImpl implements MerchantCertificationService {

    private static final Pattern EXTERNAL_REF = Pattern.compile("^(mer|scert|qcert|mat|ai|review)_[0-9a-f]{32}$");
    private static final Set<String> ALLOWED_STRUCTURED_FIELDS = Set.of(
            "FS_NAME_SUMMARY", "FS_IDENTITY_CODE_SUMMARY", "FS_LEGAL_REPRESENTATIVE_SUMMARY",
            "FS_OPERATOR_SUMMARY", "FS_ADDRESS_SUMMARY", "FS_REGISTRATION_STATUS",
            "FS_AGENCY_RELATION_SUMMARY", "FS_AGENCY_TERM_SUMMARY",
            "VS_IDENTITY_CHECK_RESULT", "VS_HOLDER_SUMMARY", "VS_AGENCY_RELATION_SUMMARY",
            "FQ_FOOD_LICENSE_SUMMARY", "FQ_PREPACKAGED_FOOD_FILING_SUMMARY",
            "FQ_OTHER_PERMIT_SUMMARY", "FQ_MINIMUM_QUALIFICATION_SUMMARY",
            "FQ_LICENSE_SUMMARY", "FQ_REGISTRATION_SUMMARY", "FQ_MINIMUM_SUMMARY",
            "VQ_REGISTRATION_CARD_SUMMARY", "VQ_LOCATION_TIME_JURISDICTION_SUMMARY",
            "VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY");
    private static final Set<String> FIXED_SUBJECT = Set.of("MAT-FS-001", "MAT-FS-002", "MAT-FS-003", "MAT-FS-004");
    private static final Set<String> FIXED_QUALIFICATION = Set.of("MAT-FQ-001", "MAT-FQ-002", "MAT-FQ-003", "MAT-FQ-004");
    private static final Set<String> FIXED_QUALIFICATION_LICENSES = Set.of("MAT-FQ-001", "MAT-FQ-002", "MAT-FQ-003");
    private static final Set<String> NO_LICENSE_MARKERS = Set.of(
            "NOT_APPLICABLE:MAT-FQ-001", "NOT_APPLICABLE:MAT-FQ-002", "NOT_APPLICABLE:MAT-FQ-003");
    private static final String MINIMUM_QUALIFICATION_SUMMARY_FIELD = "FQ_MINIMUM_QUALIFICATION_SUMMARY";
    private static final Set<String> STALL_SUBJECT = Set.of("MAT-VS-001", "MAT-VS-002", "MAT-VS-003");
    private static final Set<String> STALL_QUALIFICATION = Set.of("MAT-VQ-001", "MAT-VQ-002", "MAT-VQ-003");

    private final ScopeGuard scopeGuard;
    private final IdempotencyGuard idempotencyGuard;
    private final ExternalRefGenerator refGenerator;
    private final MerchantMapper merchantMapper;
    private final MerchantRegistrationHistoryMapper registrationHistoryMapper;
    private final SubjectCertificationMapper subjectMapper;
    private final QualificationCertificationMapper qualificationMapper;
    private final SubjectCertificationStateTransitionMapper subjectTransitionMapper;
    private final QualificationCertificationStateTransitionMapper qualificationTransitionMapper;
    private final QualificationSubjectGateHistoryMapper gateHistoryMapper;
    private final CertificationMaterialMapper materialMapper;
    private final MaterialStructuredFieldMapper structuredFieldMapper;
    private final CertificationReviewMapper reviewMapper;
    private final AiProcessingTaskMapper aiTaskMapper;
    private final AiTaskInputMapper aiTaskInputMapper;
    private final AiAssistanceResultMapper aiResultMapper;
    private final MerchantCertificationQueryMapper queryMapper;
    private final CertificationFileService certificationFileService;
    private final RequiredAuditService requiredAuditService;
    private final TodoService todoService;
    private final PostCommitSupportService postCommitSupportService;

    public MerchantCertificationServiceImpl(ScopeGuard scopeGuard,
                                            IdempotencyGuard idempotencyGuard,
                                            ExternalRefGenerator refGenerator,
                                            MerchantMapper merchantMapper,
                                            MerchantRegistrationHistoryMapper registrationHistoryMapper,
                                            SubjectCertificationMapper subjectMapper,
                                            QualificationCertificationMapper qualificationMapper,
                                            SubjectCertificationStateTransitionMapper subjectTransitionMapper,
                                            QualificationCertificationStateTransitionMapper qualificationTransitionMapper,
                                            QualificationSubjectGateHistoryMapper gateHistoryMapper,
                                            CertificationMaterialMapper materialMapper,
                                            MaterialStructuredFieldMapper structuredFieldMapper,
                                            CertificationReviewMapper reviewMapper,
                                            AiProcessingTaskMapper aiTaskMapper,
                                            AiTaskInputMapper aiTaskInputMapper,
                                            AiAssistanceResultMapper aiResultMapper,
                                            MerchantCertificationQueryMapper queryMapper,
                                            CertificationFileService certificationFileService,
                                            RequiredAuditService requiredAuditService,
                                            TodoService todoService,
                                            PostCommitSupportService postCommitSupportService) {
        this.scopeGuard = scopeGuard;
        this.idempotencyGuard = idempotencyGuard;
        this.refGenerator = refGenerator;
        this.merchantMapper = merchantMapper;
        this.registrationHistoryMapper = registrationHistoryMapper;
        this.subjectMapper = subjectMapper;
        this.qualificationMapper = qualificationMapper;
        this.subjectTransitionMapper = subjectTransitionMapper;
        this.qualificationTransitionMapper = qualificationTransitionMapper;
        this.gateHistoryMapper = gateHistoryMapper;
        this.materialMapper = materialMapper;
        this.structuredFieldMapper = structuredFieldMapper;
        this.reviewMapper = reviewMapper;
        this.aiTaskMapper = aiTaskMapper;
        this.aiTaskInputMapper = aiTaskInputMapper;
        this.aiResultMapper = aiResultMapper;
        this.queryMapper = queryMapper;
        this.certificationFileService = certificationFileService;
        this.requiredAuditService = requiredAuditService;
        this.todoService = todoService;
        this.postCommitSupportService = postCommitSupportService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> registerMerchant(
            SecurityPrincipal principal, MerchantRegistrationRequestDTO request, String idempotencyKey) {
        requireRole(principal, RoleCodes.FOOD_MERCHANT);
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:register:" + principal.accountId(), idempotencyKey, request);
        MerchantEntity existing = queryMapper.selectMerchantByAccountForUpdate(principal.accountId());
        if (decision.replayed()) {
            if (existing == null) {
                throw ApiExceptions.concurrencyConflict();
            }
            return new ServiceResult<>(toRegistration(existing), true);
        }
        if (existing != null) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        LocalDateTime now = LocalDateTime.now();
        MerchantEntity merchant = new MerchantEntity();
        merchant.setMerchantRef(refGenerator.generate("mer"));
        merchant.setAccountId(principal.accountId());
        merchant.setMerchantTypeCode(request.getMerchantTypeCode());
        merchant.setRegistrationIdentitySummary(request.getIdentitySummary().trim());
        merchant.setRegistrationIdentityFingerprint(Sha256.hex(request.getIdentityValue().trim()));
        merchant.setRegistrationStatusCode("IN_PROGRESS");
        merchant.setCreatedAt(now);
        merchant.setUpdatedAt(now);
        merchant.setVersion(0L);
        if (merchantMapper.insert(merchant) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        appendRegistrationHistory(merchant, null, "IN_PROGRESS", "REGISTRATION_SUBMITTED", principal.accountId(), decision);
        createReviewerTodo("MERCHANT_REGISTRATION_REVIEW", "商户注册待核验", "请核验商户注册信息。", null, merchant.getMerchantRef(), principal.accountId());
        audit(principal, RoleCodes.FOOD_MERCHANT, "MERCHANT_REGISTERED", "MERCHANT", merchant.getMerchantRef(),
                "SUCCESS", "REGISTRATION_SUBMITTED", decision, merchant.getMerchantRef());
        notifyAfterCommit(principal.accountId(), "MERCHANT_REGISTERED", "商户注册已提交", "注册信息已提交平台核验。", merchant.getMerchantRef());
        return new ServiceResult<>(toRegistration(merchant), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> requestProfileCorrection(
            SecurityPrincipal principal, String merchantRef, ProfileCorrectionRequestDTO request, String idempotencyKey) {
        requireRole(principal, RoleCodes.FOOD_MERCHANT);
        MerchantEntity merchant = requireOwnedMerchant(principal, merchantRef, true);
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:profile-correction:" + merchantRef + ":" + principal.accountId(), idempotencyKey, request);
        if (decision.replayed()) {
            return new ServiceResult<>(toRegistration(merchant), true);
        }
        if (!merchant.getVersion().equals(request.getExpectedVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        String oldStatus = merchant.getRegistrationStatusCode();
        merchant.setRegistrationStatusCode("CORRECTION_REQUIRED");
        if (request.getIdentitySummary() != null && !request.getIdentitySummary().isBlank()) {
            merchant.setRegistrationIdentitySummary(request.getIdentitySummary().trim());
        }
        merchant.setUpdatedAt(LocalDateTime.now());
        merchant.setVersion(merchant.getVersion() + 1);
        if (queryMapper.updateMerchant(merchant, request.getExpectedVersion()) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        appendRegistrationHistory(merchant, oldStatus, merchant.getRegistrationStatusCode(),
                "PROFILE_CORRECTION_REQUESTED", principal.accountId(), decision);
        createReviewerTodo("MERCHANT_PROFILE_CORRECTION", "商户资料待补正核验", request.getCorrectionReason(), null,
                merchant.getMerchantRef(), principal.accountId());
        audit(principal, RoleCodes.FOOD_MERCHANT, "MERCHANT_PROFILE_CORRECTION_REQUESTED", "MERCHANT", merchantRef,
                "SUCCESS", "PROFILE_CORRECTION_REQUESTED", decision, merchantRef);
        return new ServiceResult<>(toRegistration(merchant), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.CertificationCurrentVO> submitSubjectCertification(
            SecurityPrincipal principal, String merchantRef, CertificationSubmissionRequestDTO request, String idempotencyKey) {
        return submitCertification(principal, merchantRef, request, idempotencyKey, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.CertificationCurrentVO> submitQualificationCertification(
            SecurityPrincipal principal, String merchantRef, CertificationSubmissionRequestDTO request, String idempotencyKey) {
        return submitCertification(principal, merchantRef, request, idempotencyKey, false);
    }

    private ServiceResult<MerchantCertificationViews.CertificationCurrentVO> submitCertification(
            SecurityPrincipal principal, String merchantRef, CertificationSubmissionRequestDTO request,
            String idempotencyKey, boolean subject) {
        requireRole(principal, RoleCodes.FOOD_MERCHANT);
        MerchantEntity merchant = requireOwnedMerchant(principal, merchantRef, true);
        if (!"REGISTRATION_COMPLETED".equals(merchant.getRegistrationStatusCode())) {
            throw ApiExceptions.businessPrecondition("REGISTRATION_NOT_COMPLETED");
        }
        String action = subject ? "subject" : "qualification";
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:" + action + ":submission:" + merchantRef + ":" + principal.accountId(), idempotencyKey, request);
        SubjectCertificationEntity currentSubject = queryMapper.selectCurrentSubjectForUpdate(merchant.getId());
        QualificationCertificationEntity currentQualification = queryMapper.selectCurrentQualificationForUpdate(merchant.getId());
        if (decision.replayed()) {
            if (subject && currentSubject != null) {
                return new ServiceResult<>(toCurrent(currentSubject, true), true);
            }
            if (!subject && currentQualification != null) {
                return new ServiceResult<>(toCurrent(currentQualification), true);
            }
            throw ApiExceptions.concurrencyConflict();
        }
        if (!subject) {
            if (currentSubject == null || !"APPROVED_VALID".equals(currentSubject.getCurrentEffectStatusCode())) {
                throw ApiExceptions.businessPrecondition("SUBJECT_CERT_NOT_EFFECTIVE");
            }
            if (currentQualification != null && !"CLEAR".equals(currentQualification.getSubjectApplicabilityGateCode())) {
                throw ApiExceptions.businessPrecondition("SUBJECT_CERT_NOT_EFFECTIVE");
            }
        }
        CertificationMaterialPlan plan = validateMaterials(merchant.getMerchantTypeCode(), subject, request.getMaterials());
        String requestedKind = request.getProcessKindCode();
        Long expectedVersion = request.getExpectedVersion();
        if (subject) {
            validateSubmissionProcess(currentSubject, requestedKind, expectedVersion);
        } else {
            validateSubmissionProcess(currentQualification, requestedKind, expectedVersion);
        }
        String originProcessKind = subject
                ? resolveOriginProcessKind(requestedKind, currentSubject)
                : resolveOriginProcessKind(requestedKind, currentQualification);
        LocalDateTime now = LocalDateTime.now();
        Long certificationVersion = subject
                ? currentSubject == null ? 1L : currentSubject.getCertificationVersion() + 1
                : currentQualification == null ? 1L : currentQualification.getCertificationVersion() + 1;
        String oldEffect = subject ? currentSubject == null ? null : currentSubject.getCurrentEffectStatusCode()
                : currentQualification == null ? null : currentQualification.getCurrentEffectStatusCode();
        if (currentSubject != null && subject) {
            closeSubjectCurrent(currentSubject);
        }
        if (currentQualification != null && !subject) {
            closeQualificationCurrent(currentQualification);
        }
        String currentEffect = oldEffect;
        if (currentEffect == null || "FIRST".equals(requestedKind)) {
            currentEffect = "NOT_SUBMITTED";
        }
        if ("NORMAL_UPDATE".equals(requestedKind)) {
            currentEffect = "APPROVED_VALID";
        }
        if (subject) {
            SubjectCertificationEntity certification = new SubjectCertificationEntity();
            certification.setSubjectCertRef(refGenerator.generate("scert"));
            certification.setMerchantId(merchant.getId());
            certification.setCertificationVersion(certificationVersion);
            certification.setCurrentMarker(true);
            certification.setCurrentEffectStatusCode(currentEffect);
            certification.setProcessKindCode(requestedKind);
            certification.setOriginProcessKindCode(originProcessKind);
            certification.setProcessStatusCode("IN_REVIEW");
            certification.setCreatedAt(now);
            certification.setUpdatedAt(now);
            certification.setVersion(0L);
            insertSubjectSubmission(certification, currentSubject, plan, request, principal, decision);
            return new ServiceResult<>(toCurrent(certification, true), false);
        }
        QualificationCertificationEntity certification = new QualificationCertificationEntity();
        certification.setQualificationCertRef(refGenerator.generate("qcert"));
        certification.setMerchantId(merchant.getId());
        certification.setCertificationVersion(certificationVersion);
        certification.setCurrentMarker(true);
        certification.setCurrentEffectStatusCode(currentEffect);
        certification.setProcessKindCode(requestedKind);
        certification.setOriginProcessKindCode(originProcessKind);
        certification.setProcessStatusCode("IN_REVIEW");
        certification.setSubjectApplicabilityGateCode("CLEAR");
        certification.setCreatedAt(now);
        certification.setUpdatedAt(now);
        certification.setVersion(0L);
        insertQualificationSubmission(certification, currentQualification, plan, request, principal, decision);
        return new ServiceResult<>(toCurrent(certification), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.AiTaskVO> createAiTask(
            SecurityPrincipal principal, String submissionRef, AiTaskCreateRequestDTO request, String idempotencyKey) {
        requireRole(principal, RoleCodes.FOOD_MERCHANT);
        if (!EXTERNAL_REF.matcher(submissionRef).matches()) {
            throw ApiExceptions.notFound();
        }
        CertificationTarget target = resolveTarget(submissionRef);
        MerchantEntity merchant = requireOwnedMerchant(principal, target.merchantRef(), true);
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:ai-task:" + submissionRef + ":" + principal.accountId(), idempotencyKey, request);
        if (decision.replayed()) {
            AiProcessingTaskEntity existing = findTaskForSubmission(submissionRef);
            if (existing == null) {
                throw ApiExceptions.concurrencyConflict();
            }
            return new ServiceResult<>(toAiTask(existing), true);
        }
        List<CertificationMaterialEntity> materials = target.subject() != null
                ? queryMapper.selectMaterialsBySubject(target.subject().getId())
                : queryMapper.selectMaterialsByQualification(target.qualification().getId());
        if (materials.isEmpty()) {
            throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
        }
        LocalDateTime now = LocalDateTime.now();
        AiProcessingTaskEntity task = new AiProcessingTaskEntity();
        task.setTaskRef(refGenerator.generate("ai"));
        task.setSubjectCertificationId(target.subject() == null ? null : target.subject().getId());
        task.setQualificationCertificationId(target.qualification() == null ? null : target.qualification().getId());
        task.setCertificationVersion(target.certificationVersion());
        task.setTaskTypeCode(request.getTaskTypeCode());
        task.setTaskStatusCode("FAILED");
        task.setCreatedByAccountId(principal.accountId());
        task.setStartedAt(now);
        task.setCompletedAt(now);
        task.setFailureReason("未配置官方 AI 提供方，已转人工继续处理。");
        task.setCreatedAt(now);
        task.setUpdatedAt(now);
        task.setVersion(0L);
        if (aiTaskMapper.insert(task) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        for (CertificationMaterialEntity material : materials) {
            AiTaskInputEntity input = new AiTaskInputEntity();
            input.setAiProcessingTaskId(task.getId());
            input.setMerchantMaterialId(material.getId());
            input.setInputSummary("认证材料 " + material.getMaterialCode() + " 的最小输入摘要。");
            input.setInputSha256(Sha256.hex(material.getMaterialRef() + ":" + material.getMaterialCode()));
            input.setCreatedAt(now);
            if (aiTaskInputMapper.insert(input) != 1) {
                throw ApiExceptions.dependencyUnavailable();
            }
        }
        AiAssistanceResultEntity result = new AiAssistanceResultEntity();
        result.setAiProcessingTaskId(task.getId());
        result.setProviderCode("LOCAL_UNVERIFIED_FALLBACK");
        result.setCandidateResultJson("{}");
        result.setFailureReason(task.getFailureReason());
        result.setUnverified(true);
        result.setUnofficialSimulation(true);
        result.setGeneratedAt(now);
        if (aiResultMapper.insert(result) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        createReviewerTodo("AI_TASK_MANUAL_FOLLOW_UP", "AI 辅助任务待人工接管", task.getFailureReason(), null,
                task.getTaskRef(), principal.accountId());
        audit(principal, RoleCodes.FOOD_MERCHANT, "AI_TASK_CREATED", "AI_TASK", task.getTaskRef(),
                "SUCCESS", "AI_FAILED_TRANSFERRED_TO_HUMAN", decision, task.getTaskRef());
        notifyAfterCommit(merchant.getAccountId(), "AI_TASK_CREATED", "AI 辅助任务已转人工", task.getFailureReason(), task.getTaskRef());
        return new ServiceResult<>(toAiTask(task), false);
    }

    @Override
    @Transactional(readOnly = true)
    public MerchantCertificationViews.AiTaskVO readAiTask(SecurityPrincipal principal, String taskRef) {
        requireRole(principal, RoleCodes.PLATFORM_CERT_REVIEWER);
        if (!EXTERNAL_REF.matcher(taskRef).matches()) {
            throw ApiExceptions.notFound();
        }
        AiProcessingTaskEntity task = aiTaskMapper.selectOne(
                Wrappers.<AiProcessingTaskEntity>lambdaQuery().eq(AiProcessingTaskEntity::getTaskRef, taskRef));
        if (task == null) {
            throw ApiExceptions.notFound();
        }
        requireReviewerDuty(principal, taskRef);
        return toAiTask(task);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.CertificationCurrentVO> reviewCertification(
            SecurityPrincipal principal, String submissionRef, CertificationReviewRequestDTO request, String idempotencyKey) {
        requireRole(principal, RoleCodes.PLATFORM_CERT_REVIEWER);
        CertificationTarget target = resolveTarget(submissionRef);
        requireReviewable(target);
        requireReviewerDuty(principal, submissionRef);
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "certification:review:" + submissionRef + ":" + principal.accountId(), idempotencyKey, request);
        if (decision.replayed()) {
            return new ServiceResult<>(toCurrent(target), true);
        }
        Long expectedVersion = request.getExpectedVersion();
        if (!expectedVersion.equals(target.version())) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (target.qualification() != null && "SUBJECT_INVALID_SUSPENDED".equals(target.qualification().getSubjectApplicabilityGateCode())) {
            throw ApiExceptions.businessPrecondition("SUBJECT_CERT_NOT_EFFECTIVE");
        }
        LocalDateTime now = LocalDateTime.now();
        validateReviewRequest(request, now);
        String oldEffect = target.currentEffect();
        String oldProcess = target.processStatus();
        String nextEffect = calculateReviewedEffect(target, request);
        boolean correctionRequired = "CORRECTION_REQUIRED".equals(request.getConclusionCode());
        boolean manualGateClear = target.qualification() != null
                && "SUBJECT_RECHECK_REQUIRED".equals(target.qualification().getSubjectApplicabilityGateCode())
                && "APPROVED".equals(request.getConclusionCode());
        CertificationReviewEntity review = newReview(target, request, principal.accountId(), now);
        reviewMapper.insert(review);
        if (target.qualification() != null && "APPROVED".equals(request.getConclusionCode())) {
            confirmQualificationMinimumSummary(target.qualification(), principal.accountId(), now, request);
        }
        if (target.subject() != null) {
            SubjectCertificationEntity item = target.subject();
            item.setCurrentEffectStatusCode(nextEffect);
            if (correctionRequired) {
                preserveCorrectionOrigin(item);
                item.setProcessKindCode("CORRECTION");
            }
            item.setProcessStatusCode(correctionRequired ? "CORRECTION_REQUIRED" : "CLOSED");
            item.setDecisionCode(request.getConclusionCode());
            item.setDecisionReason(request.getReasonSummary());
            item.setDecidedByAccountId(principal.accountId());
            item.setDecidedAt(now);
            if (!correctionRequired) {
                item.setInvalidationReasonCode(nextEffect.equals("INVALIDATED")
                        ? request.getInvalidationReasonCode() : null);
                item.setEffectiveAt("APPROVED_VALID".equals(nextEffect) ? now : item.getEffectiveAt());
            }
            item.setUpdatedAt(now);
            item.setVersion(item.getVersion() + 1);
            if (queryMapper.updateSubject(item, expectedVersion) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            appendSubjectTransitions(item, oldEffect, nextEffect, oldProcess,
                    correctionRequired ? "CORRECTION_REQUIRED" : "CLOSED", principal.accountId(), now);
            if ("APPROVED_VALID".equals(oldEffect) && !"APPROVED_VALID".equals(nextEffect)) {
                suspendQualification(target.merchantId(), item, principal.accountId(), now);
            } else if (!"APPROVED_VALID".equals(oldEffect) && "APPROVED_VALID".equals(nextEffect)) {
                markQualificationRecheckRequired(target.merchantId(), item, principal.accountId(), now);
            }
        } else {
            QualificationCertificationEntity item = target.qualification();
            item.setCurrentEffectStatusCode(nextEffect);
            if (correctionRequired) {
                preserveCorrectionOrigin(item);
                item.setProcessKindCode("CORRECTION");
            }
            item.setProcessStatusCode(correctionRequired ? "CORRECTION_REQUIRED" : "CLOSED");
            item.setDecisionCode(request.getConclusionCode());
            item.setDecisionReason(request.getReasonSummary());
            item.setDecidedByAccountId(principal.accountId());
            item.setDecidedAt(now);
            if (!correctionRequired) {
                item.setInvalidationReasonCode(nextEffect.equals("INVALIDATED")
                        ? request.getInvalidationReasonCode() : null);
                item.setEffectiveAt("APPROVED_VALID".equals(nextEffect) ? now : item.getEffectiveAt());
            }
            if (manualGateClear) {
                String before = item.getSubjectApplicabilityGateCode();
                SubjectCertificationEntity subject = queryMapper.selectCurrentSubjectForUpdate(item.getMerchantId());
                if (subject == null || !Boolean.TRUE.equals(subject.getCurrentMarker())
                        || !item.getMerchantId().equals(subject.getMerchantId())
                        || !"APPROVED_VALID".equals(subject.getCurrentEffectStatusCode())
                        || (subject.getExpiresAt() != null && !subject.getExpiresAt().isAfter(now))
                        || item.getSubjectGateSubjectCertificationVersion() == null
                        || !item.getSubjectGateSubjectCertificationVersion().equals(subject.getCertificationVersion())) {
                    throw ApiExceptions.businessPrecondition("SUBJECT_CERT_NOT_EFFECTIVE");
                }
                item.setSubjectApplicabilityGateCode("CLEAR");
                item.setSubjectGateChangedAt(null);
                item.setSubjectGateReasonCode(null);
                item.setSubjectGateSubjectCertificationVersion(null);
                item.setSubjectGateLastReviewedAt(now);
                item.setSubjectGateLastReviewedByAccountId(principal.accountId());
                appendGateHistory(item, subject.getId(), subject.getCertificationVersion(), before, "CLEAR", "MANUAL_RECHECK",
                        "MANUAL_RECHECK", principal.accountId(), "PLATFORM_CERT_REVIEWER", now, review.getId());
            }
            item.setUpdatedAt(now);
            item.setVersion(item.getVersion() + 1);
            if (queryMapper.updateQualification(item, expectedVersion) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            appendQualificationTransitions(item, oldEffect, nextEffect, oldProcess,
                    correctionRequired ? "CORRECTION_REQUIRED" : "CLOSED", principal.accountId(), now);
        }
        if ("CORRECTION_REQUIRED".equals(request.getConclusionCode())) {
            createReviewerTodo("CERTIFICATION_RECTIFICATION", "认证材料待补正", request.getReasonSummary(),
                    request.getRectificationDueAt(), submissionRef, principal.accountId());
        }
        audit(principal, RoleCodes.PLATFORM_CERT_REVIEWER, "CERTIFICATION_REVIEWED", "CERTIFICATION", submissionRef,
                "SUCCESS", request.getConclusionCode(), decision, submissionRef);
        return new ServiceResult<>(toCurrent(target), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.CertificationCurrentVO> requestRectification(
            SecurityPrincipal principal, String submissionRef, CertificationRectificationRequestDTO request,
            String idempotencyKey) {
        requireRole(principal, RoleCodes.PLATFORM_CERT_REVIEWER);
        CertificationTarget target = resolveTarget(submissionRef);
        requireReviewable(target);
        requireReviewerDuty(principal, submissionRef);
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "certification:rectification:" + submissionRef + ":" + principal.accountId(), idempotencyKey, request);
        if (decision.replayed()) {
            return new ServiceResult<>(toCurrent(target), true);
        }
        if (!request.getExpectedVersion().equals(target.version())) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (request.getRectificationDueAt() == null
                || !request.getRectificationDueAt().isAfter(LocalDateTime.now())) {
            throw ApiExceptions.validation("补正截止时间必须晚于当前时间。" );
        }
        LocalDateTime now = LocalDateTime.now();
        CertificationReviewEntity review = newReview(target, request, principal.accountId(), now);
        reviewMapper.insert(review);
        String oldProcess = target.processStatus();
        if (target.subject() != null) {
            SubjectCertificationEntity item = target.subject();
            preserveCorrectionOrigin(item);
            item.setProcessKindCode("CORRECTION");
            item.setProcessStatusCode("CORRECTION_REQUIRED");
            item.setDecisionCode("CORRECTION_REQUIRED");
            item.setDecisionReason(request.getReasonSummary());
            item.setUpdatedAt(now);
            item.setVersion(item.getVersion() + 1);
            if (queryMapper.updateSubject(item, request.getExpectedVersion()) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            appendSubjectTransitions(item, item.getCurrentEffectStatusCode(), item.getCurrentEffectStatusCode(),
                    oldProcess, "CORRECTION_REQUIRED", principal.accountId(), now);
        } else {
            QualificationCertificationEntity item = target.qualification();
            preserveCorrectionOrigin(item);
            item.setProcessKindCode("CORRECTION");
            item.setProcessStatusCode("CORRECTION_REQUIRED");
            item.setDecisionCode("CORRECTION_REQUIRED");
            item.setDecisionReason(request.getReasonSummary());
            item.setUpdatedAt(now);
            item.setVersion(item.getVersion() + 1);
            if (queryMapper.updateQualification(item, request.getExpectedVersion()) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            appendQualificationTransitions(item, item.getCurrentEffectStatusCode(), item.getCurrentEffectStatusCode(),
                    oldProcess, "CORRECTION_REQUIRED", principal.accountId(), now);
        }
        createReviewerTodo("CERTIFICATION_RECTIFICATION", "认证材料待补正", request.getCorrectionScope(),
                request.getRectificationDueAt(), submissionRef, principal.accountId());
        audit(principal, RoleCodes.PLATFORM_CERT_REVIEWER, "CERTIFICATION_RECTIFICATION_REQUESTED", "CERTIFICATION",
                submissionRef, "SUCCESS", "CORRECTION_REQUIRED", decision, submissionRef);
        return new ServiceResult<>(toCurrent(target), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.AiTaskVO> correctAiAssistance(
            SecurityPrincipal principal, String taskRef, AiAssistanceCorrectionRequestDTO request, String idempotencyKey) {
        requireRole(principal, RoleCodes.PLATFORM_CERT_REVIEWER);
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "ai:correction:" + taskRef + ":" + principal.accountId(), idempotencyKey, request);
        AiProcessingTaskEntity task = aiTaskMapper.selectOne(
                Wrappers.<AiProcessingTaskEntity>lambdaQuery().eq(AiProcessingTaskEntity::getTaskRef, taskRef));
        if (task == null) {
            throw ApiExceptions.notFound();
        }
        requireReviewerDuty(principal, taskRef);
        if (decision.replayed()) {
            return new ServiceResult<>(toAiTask(task), true);
        }
        if (!request.getExpectedVersion().equals(task.getVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (!("FAILED".equals(task.getTaskStatusCode()) || "LOW_CONFIDENCE".equals(task.getTaskStatusCode())
                || "UNRECOGNIZED".equals(task.getTaskStatusCode()) || "CONFLICT".equals(task.getTaskStatusCode())
                || "PENDING_MANUAL".equals(task.getTaskStatusCode()) || "TRANSFERRED_TO_HUMAN".equals(task.getTaskStatusCode()))) {
            throw ApiExceptions.businessPrecondition("AI_CORRECTION_NOT_ALLOWED");
        }
        LocalDateTime now = LocalDateTime.now();
        task.setTaskStatusCode("CORRECTED");
        task.setUpdatedAt(now);
        task.setVersion(task.getVersion() + 1);
        if (aiTaskMapper.updateById(task) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        AiAssistanceResultEntity result = new AiAssistanceResultEntity();
        result.setAiProcessingTaskId(task.getId());
        result.setProviderCode("HUMAN_CORRECTION");
        result.setCandidateResultJson(request.getCorrectedResultJson());
        result.setFailureReason(request.getCorrectionReason());
        result.setUnverified(true);
        result.setUnofficialSimulation(false);
        result.setGeneratedAt(now);
        if (aiResultMapper.insert(result) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        audit(principal, RoleCodes.PLATFORM_CERT_REVIEWER, "AI_ASSISTANCE_CORRECTED", "AI_TASK", taskRef,
                "SUCCESS", "HUMAN_CORRECTION", decision, taskRef);
        return new ServiceResult<>(toAiTask(task), false);
    }

    @Override
    @Transactional(readOnly = true)
    public MerchantCertificationViews.CertificationSummaryVO queryCertificationSummary(
            SecurityPrincipal principal, String merchantRef) {
        ScopeGuard.RoleContext role = requireAnyRole(principal, Set.of(RoleCodes.FOOD_MERCHANT, RoleCodes.PLATFORM_CERT_REVIEWER));
        MerchantEntity merchant = queryMapper.selectMerchantByRef(merchantRef);
        if (merchant == null || (RoleCodes.FOOD_MERCHANT.equals(role.roleCode())
                && !merchant.getAccountId().equals(principal.accountId()))) {
            throw ApiExceptions.notFound();
        }
        SubjectCertificationEntity subject = queryMapper.selectCurrentSubjectForUpdate(merchant.getId());
        QualificationCertificationEntity qualification = queryMapper.selectCurrentQualificationForUpdate(merchant.getId());
        if (qualification == null) {
            throw ApiExceptions.businessPrecondition("SUMMARY_NOT_AVAILABLE");
        }
        MerchantCertificationViews.CertificationSummaryVO vo = new MerchantCertificationViews.CertificationSummaryVO();
        vo.setMerchantRef(merchant.getMerchantRef());
        vo.setMerchantTypeCode(merchant.getMerchantTypeCode());
        vo.setRegistrationCompleted("REGISTRATION_COMPLETED".equals(merchant.getRegistrationStatusCode()));
        vo.setSubjectCurrentEffectStatusCode(subject == null ? "NOT_SUBMITTED" : subject.getCurrentEffectStatusCode());
        vo.setQualificationCurrentEffectStatusCode(qualification.getCurrentEffectStatusCode());
        vo.setQualificationApplicabilityGate(qualification.getSubjectApplicabilityGateCode());
        vo.setQualificationUsable("APPROVED_VALID".equals(qualification.getCurrentEffectStatusCode())
                && "CLEAR".equals(qualification.getSubjectApplicabilityGateCode()));
        vo.setCertificationVersion(qualification.getCertificationVersion());
        vo.setEffectiveAt(qualification.getEffectiveAt());
        vo.setExpiresAt(qualification.getExpiresAt());
        vo.setManualConclusionSummary(qualification.getDecisionReason());
        return vo;
    }

    private void insertSubjectSubmission(SubjectCertificationEntity certification, SubjectCertificationEntity old,
                                         CertificationMaterialPlan plan, CertificationSubmissionRequestDTO request,
                                         SecurityPrincipal principal, IdempotencyGuard.Decision decision) {
        if (subjectMapper.insert(certification) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        appendSubjectTransitions(certification, old == null ? null : old.getCurrentEffectStatusCode(),
                certification.getCurrentEffectStatusCode(), old == null ? null : old.getProcessStatusCode(),
                certification.getProcessStatusCode(), principal.accountId(), LocalDateTime.now());
        insertMaterials(certification.getId(), null, certification.getCertificationVersion(), plan, request, principal);
        createReviewerTodo("SUBJECT_CERTIFICATION_REVIEW", "主体认证待审核", "请完成主体认证人工审核。", null,
                certification.getSubjectCertRef(), principal.accountId());
        audit(principal, RoleCodes.FOOD_MERCHANT, "SUBJECT_CERTIFICATION_SUBMITTED", "CERTIFICATION",
                certification.getSubjectCertRef(), "SUCCESS", certification.getProcessKindCode(), decision,
                certification.getSubjectCertRef());
    }

    private void insertQualificationSubmission(QualificationCertificationEntity certification, QualificationCertificationEntity old,
                                               CertificationMaterialPlan plan, CertificationSubmissionRequestDTO request,
                                               SecurityPrincipal principal, IdempotencyGuard.Decision decision) {
        if (qualificationMapper.insert(certification) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        appendQualificationTransitions(certification, old == null ? null : old.getCurrentEffectStatusCode(),
                certification.getCurrentEffectStatusCode(), old == null ? null : old.getProcessStatusCode(),
                certification.getProcessStatusCode(), principal.accountId(), LocalDateTime.now());
        insertMaterials(null, certification.getId(), certification.getCertificationVersion(), plan, request, principal);
        createReviewerTodo("QUALIFICATION_CERTIFICATION_REVIEW", "资质认证待审核", "请完成经营资质人工审核。", null,
                certification.getQualificationCertRef(), principal.accountId());
        audit(principal, RoleCodes.FOOD_MERCHANT, "QUALIFICATION_CERTIFICATION_SUBMITTED", "CERTIFICATION",
                certification.getQualificationCertRef(), "SUCCESS", certification.getProcessKindCode(), decision,
                certification.getQualificationCertRef());
    }

    private void insertMaterials(Long subjectId, Long qualificationId, Long certificationVersion,
                                 CertificationMaterialPlan plan, CertificationSubmissionRequestDTO request,
                                 SecurityPrincipal principal) {
        for (CertificationMaterialRequestDTO item : request.getMaterials()) {
            LocalDateTime now = LocalDateTime.now();
            CertificationMaterialEntity material = new CertificationMaterialEntity();
            material.setMaterialRef(refGenerator.generate("mat"));
            material.setSubjectCertificationId(subjectId);
            material.setQualificationCertificationId(qualificationId);
            material.setMaterialCode(item.getMaterialCode());
            material.setMaterialVersion(item.getMaterialVersion() == null ? certificationVersion : item.getMaterialVersion());
            material.setApplicabilityCode("REQUIRED");
            material.setMaterialStatusCode("SUBMITTED");
            material.setSubmittedByAccountId(principal.accountId());
            material.setSubmittedAt(now);
            material.setCreatedAt(now);
            material.setUpdatedAt(now);
            material.setVersion(0L);
            if (materialMapper.insert(material) != 1) {
                throw ApiExceptions.dependencyUnavailable();
            }
            certificationFileService.bindExistingFiles(material.getId(), principal.accountId(), item.getFileRefs());
            if (item.getStructuredFields() != null) {
                insertStructuredFields(material.getId(), item.getMaterialCode(), item.getStructuredFields(), principal.accountId(), now);
            }
        }
    }

    private void confirmQualificationMinimumSummary(QualificationCertificationEntity qualification,
                                                    Long reviewerAccountId, LocalDateTime now,
                                                    CertificationReviewRequestDTO request) {
        List<CertificationMaterialEntity> materials = queryMapper.selectMaterialsByQualification(qualification.getId());
        if (materials.isEmpty()) {
            throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
        }
        if ("FOOD_STALL".equals(queryMapper.selectMerchantTypeByQualification(qualification.getId()))) {
            confirmFoodStallQualificationMaterials(qualification, materials, reviewerAccountId, now);
            return;
        }
        CertificationMaterialEntity summary = materials.stream()
                .filter(item -> "MAT-FQ-004".equals(item.getMaterialCode()))
                .findFirst().orElse(null);
        List<MaterialStructuredFieldEntity> summaryFields = summary == null ? List.of() : structuredFieldMapper.selectList(
                Wrappers.<MaterialStructuredFieldEntity>lambdaQuery()
                        .eq(MaterialStructuredFieldEntity::getMerchantMaterialId, summary.getId()));
        boolean hasMinimumSummary = summaryFields.stream()
                .anyMatch(field -> MINIMUM_QUALIFICATION_SUMMARY_FIELD.equals(field.getFieldCode())
                        && field.getFieldValueSummary() != null
                        && !field.getFieldValueSummary().isBlank());
        if (summary == null || !hasMinimumSummary) {
            throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
        }
        Set<String> materialCodes = materials.stream()
                .map(CertificationMaterialEntity::getMaterialCode)
                .collect(java.util.stream.Collectors.toSet());
        if (materialCodes.equals(Set.of("MAT-FQ-004"))) {
            if (!hasNoLicenseEvidence(request.getCorrectionScope())) {
                throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
            }
            for (String materialCode : FIXED_QUALIFICATION_LICENSES) {
                CertificationMaterialEntity notApplicable = new CertificationMaterialEntity();
                notApplicable.setMaterialRef(refGenerator.generate("mat"));
                notApplicable.setQualificationCertificationId(qualification.getId());
                notApplicable.setMaterialCode(materialCode);
                notApplicable.setMaterialVersion(qualification.getCertificationVersion());
                notApplicable.setApplicabilityCode("NOT_APPLICABLE");
                notApplicable.setMaterialStatusCode("ACCEPTED");
                notApplicable.setSubmittedByAccountId(reviewerAccountId);
                notApplicable.setSubmittedAt(now);
                notApplicable.setManuallyConfirmedAt(now);
                notApplicable.setManuallyConfirmedByAccountId(reviewerAccountId);
                notApplicable.setCreatedAt(now);
                notApplicable.setUpdatedAt(now);
                notApplicable.setVersion(0L);
                if (materialMapper.insert(notApplicable) != 1) {
                    throw ApiExceptions.dependencyUnavailable();
                }
            }
        }
        materialMapper.update(null, Wrappers.<CertificationMaterialEntity>lambdaUpdate()
                .eq(CertificationMaterialEntity::getId, summary.getId())
                .set(CertificationMaterialEntity::getApplicabilityCode, "REQUIRED")
                .set(CertificationMaterialEntity::getMaterialStatusCode, "ACCEPTED")
                .set(CertificationMaterialEntity::getManuallyConfirmedAt, now)
                .set(CertificationMaterialEntity::getManuallyConfirmedByAccountId, reviewerAccountId));
        structuredFieldMapper.update(null, Wrappers.<MaterialStructuredFieldEntity>lambdaUpdate()
                .eq(MaterialStructuredFieldEntity::getMerchantMaterialId, summary.getId())
                .set(MaterialStructuredFieldEntity::getManuallyConfirmed, true)
                .set(MaterialStructuredFieldEntity::getCorrectedByAccountId, reviewerAccountId)
                .set(MaterialStructuredFieldEntity::getCorrectedAt, now)
                .set(MaterialStructuredFieldEntity::getUpdatedAt, now));
    }

    private void confirmFoodStallQualificationMaterials(QualificationCertificationEntity qualification,
                                                        List<CertificationMaterialEntity> materials,
                                                        Long reviewerAccountId, LocalDateTime now) {
        for (String requiredCode : STALL_QUALIFICATION) {
            CertificationMaterialEntity material = materials.stream()
                    .filter(item -> requiredCode.equals(item.getMaterialCode()))
                    .findFirst().orElse(null);
            if (material == null || !qualification.getCertificationVersion().equals(material.getMaterialVersion())
                    || !"REQUIRED".equals(material.getApplicabilityCode())) {
                throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
            }
            if (materialMapper.update(null, Wrappers.<CertificationMaterialEntity>lambdaUpdate()
                    .eq(CertificationMaterialEntity::getId, material.getId())
                    .set(CertificationMaterialEntity::getApplicabilityCode, "REQUIRED")
                    .set(CertificationMaterialEntity::getMaterialStatusCode, "ACCEPTED")
                    .set(CertificationMaterialEntity::getManuallyConfirmedAt, now)
                    .set(CertificationMaterialEntity::getManuallyConfirmedByAccountId, reviewerAccountId)
                    .set(CertificationMaterialEntity::getUpdatedAt, now)) != 1) {
                throw ApiExceptions.dependencyUnavailable();
            }
        }
    }

    private void insertStructuredFields(Long materialId, String materialCode, Map<String, String> fields,
                                        Long accountId, LocalDateTime now) {
        String prefix = materialCode.substring(4, 6);
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            if (!ALLOWED_STRUCTURED_FIELDS.contains(entry.getKey()) || !entry.getKey().startsWith(prefix + "_")) {
                throw ApiExceptions.businessPrecondition("INPUT_NOT_ALLOWED");
            }
            MaterialStructuredFieldEntity field = new MaterialStructuredFieldEntity();
            field.setMerchantMaterialId(materialId);
            field.setFieldCode(entry.getKey());
            field.setFieldValueSummary(trim(entry.getValue(), 1000));
            field.setFieldValueSha256(Sha256.hex(entry.getValue()));
            field.setManuallyConfirmed(false);
            field.setCreatedAt(now);
            field.setUpdatedAt(now);
            if (structuredFieldMapper.insert(field) != 1) {
                throw ApiExceptions.dependencyUnavailable();
            }
        }
    }

    private CertificationMaterialPlan validateMaterials(String merchantType, boolean subject,
                                                         List<CertificationMaterialRequestDTO> materials) {
        Set<String> allowed = subject
                ? "FIXED_FOOD_MERCHANT".equals(merchantType) ? FIXED_SUBJECT : STALL_SUBJECT
                : "FIXED_FOOD_MERCHANT".equals(merchantType) ? FIXED_QUALIFICATION : STALL_QUALIFICATION;
        if (materials == null || materials.isEmpty()) {
            throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
        }
        Set<String> actual = new HashSet<>();
        CertificationMaterialRequestDTO qualificationSummary = null;
        for (CertificationMaterialRequestDTO material : materials) {
            String code = material.getMaterialCode();
            if (!actual.add(code)) {
                throw ApiExceptions.businessPrecondition("INPUT_NOT_ALLOWED");
            }
            if (!allowed.contains(code)) {
                throw ApiExceptions.businessPrecondition(code.startsWith("MAT-NC") || code.startsWith("MAT-ACT")
                        ? "INPUT_NOT_ALLOWED" : "MATERIAL_INAPPLICABLE");
            }
            if (material.getFileRefs() == null || material.getFileRefs().isEmpty()) {
                throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
            }
            if (!subject && "MAT-FQ-004".equals(code)) {
                qualificationSummary = material;
            }
        }
        if (subject || "FOOD_STALL".equals(merchantType)) {
            if (!actual.equals(allowed)) {
                throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
            }
        } else {
            if (!actual.contains("MAT-FQ-004")) {
                throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
            }
            if (qualificationSummary == null || qualificationSummary.getStructuredFields() == null
                    || !hasMinimumQualificationSummary(qualificationSummary.getStructuredFields())) {
                throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
            }
        }
        return new CertificationMaterialPlan(materials);
    }

    private boolean hasMinimumQualificationSummary(Map<String, String> fields) {
        String value = fields.get(MINIMUM_QUALIFICATION_SUMMARY_FIELD);
        return value != null && !value.isBlank();
    }

    private boolean hasNoLicenseEvidence(String correctionScope) {
        if (correctionScope == null || correctionScope.isBlank()) {
            return false;
        }
        Set<String> markers = new HashSet<>();
        for (String marker : correctionScope.split(",")) {
            if (!markers.add(marker.trim())) {
                return false;
            }
        }
        return markers.equals(NO_LICENSE_MARKERS);
    }

    private void validateSubmissionProcess(Object current, String requestedKind, Long expectedVersion) {
        if (current == null) {
            if (!"FIRST".equals(requestedKind)) {
                throw ApiExceptions.businessPrecondition("CERTIFICATION_FIRST_SUBMISSION_NOT_ALLOWED");
            }
            return;
        }
        Long currentVersion = current instanceof SubjectCertificationEntity subject
                ? subject.getVersion() : ((QualificationCertificationEntity) current).getVersion();
        if (expectedVersion == null || !expectedVersion.equals(currentVersion)) {
            throw ApiExceptions.concurrencyConflict();
        }
        String effect = current instanceof SubjectCertificationEntity subject
                ? subject.getCurrentEffectStatusCode() : ((QualificationCertificationEntity) current).getCurrentEffectStatusCode();
        String status = current instanceof SubjectCertificationEntity subject
                ? subject.getProcessStatusCode() : ((QualificationCertificationEntity) current).getProcessStatusCode();
        if ("FIRST".equals(requestedKind) || ("CORRECTION".equals(requestedKind) && !"CORRECTION_REQUIRED".equals(status))) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_CASE_ALREADY_IN_REVIEW");
        }
        if ("NORMAL_UPDATE".equals(requestedKind) && !"APPROVED_VALID".equals(effect)) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_NORMAL_UPDATE_NOT_ALLOWED");
        }
        if ("REAUTHENTICATION".equals(requestedKind) && "APPROVED_VALID".equals(effect)) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_REAUTHENTICATION_NOT_ALLOWED");
        }
    }

    private String resolveOriginProcessKind(String requestedKind, Object current) {
        if (!"CORRECTION".equals(requestedKind)) {
            return requestedKind;
        }
        String origin = current instanceof SubjectCertificationEntity subject
                ? subject.getOriginProcessKindCode()
                : ((QualificationCertificationEntity) current).getOriginProcessKindCode();
        if (origin == null) {
            origin = current instanceof SubjectCertificationEntity subject
                    ? subject.getProcessKindCode()
                    : ((QualificationCertificationEntity) current).getProcessKindCode();
        }
        if (!Set.of("FIRST", "NORMAL_UPDATE", "REAUTHENTICATION").contains(origin)) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_CORRECTION_NOT_ALLOWED");
        }
        return origin;
    }

    private void preserveCorrectionOrigin(SubjectCertificationEntity item) {
        if (item.getOriginProcessKindCode() == null) {
            item.setOriginProcessKindCode(item.getProcessKindCode());
        }
    }

    private void preserveCorrectionOrigin(QualificationCertificationEntity item) {
        if (item.getOriginProcessKindCode() == null) {
            item.setOriginProcessKindCode(item.getProcessKindCode());
        }
    }

    private void requireReviewable(CertificationTarget target) {
        if ("CLOSED".equals(target.processStatus())) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_CASE_ALREADY_IN_REVIEW");
        }
    }

    private void closeSubjectCurrent(SubjectCertificationEntity current) {
        Long expected = current.getVersion();
        current.setCurrentMarker(false);
        current.setVersion(expected + 1);
        current.setUpdatedAt(LocalDateTime.now());
        if (queryMapper.updateSubject(current, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
    }

    private void closeQualificationCurrent(QualificationCertificationEntity current) {
        Long expected = current.getVersion();
        current.setCurrentMarker(false);
        current.setVersion(expected + 1);
        current.setUpdatedAt(LocalDateTime.now());
        if (queryMapper.updateQualification(current, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
    }

    private String calculateReviewedEffect(CertificationTarget target, CertificationReviewRequestDTO request) {
        if ("APPROVED".equals(request.getConclusionCode())) {
            if (target.qualification() != null && !"CLEAR".equals(target.qualification().getSubjectApplicabilityGateCode())
                    && !"SUBJECT_RECHECK_REQUIRED".equals(target.qualification().getSubjectApplicabilityGateCode())) {
                throw ApiExceptions.businessPrecondition("SUBJECT_CERT_NOT_EFFECTIVE");
            }
            return "APPROVED_VALID";
        }
        if ("CORRECTION_REQUIRED".equals(request.getConclusionCode())) {
            return target.currentEffect();
        }
        if ("FIRST".equals(target.originProcessKind())) {
            return "REJECTED";
        }
        if ("NORMAL_UPDATE".equals(target.originProcessKind())) {
            if (request.getExistingBasisStillValid() == null) {
                throw ApiExceptions.validation("正常更新不通过必须明确旧认证依据是否仍有效。" );
            }
            if (request.getExistingBasisStillValid()) {
                return "APPROVED_VALID";
            }
            if (request.getInvalidationReasonCode() == null) {
                throw ApiExceptions.validation("旧认证依据失效时必须提供明确失效原因。" );
            }
            return "INVALIDATED";
        }
        return target.currentEffect();
    }

    private void validateReviewRequest(CertificationReviewRequestDTO request, LocalDateTime now) {
        if ("CORRECTION_REQUIRED".equals(request.getConclusionCode())) {
            if (request.getRectificationDueAt() == null || !request.getRectificationDueAt().isAfter(now)) {
                throw ApiExceptions.validation("补正结论必须由审核人设置未来截止时间。" );
            }
            if (request.getCorrectionScope() == null || request.getCorrectionScope().isBlank()) {
                throw ApiExceptions.validation("补正结论必须说明补正范围。" );
            }
        } else if (request.getRectificationDueAt() != null) {
            throw ApiExceptions.validation("非补正结论不得设置补正截止时间。" );
        }
    }

    private CertificationReviewEntity newReview(CertificationTarget target, Object request, Long reviewer, LocalDateTime now) {
        CertificationReviewEntity review = new CertificationReviewEntity();
        review.setReviewRef(refGenerator.generate("review"));
        review.setSubjectCertificationId(target.subject() == null ? null : target.subject().getId());
        review.setQualificationCertificationId(target.qualification() == null ? null : target.qualification().getId());
        review.setCertificationVersion(target.certificationVersion());
        if (request instanceof CertificationReviewRequestDTO item) {
            review.setConclusionCode(item.getConclusionCode());
            review.setReasonSummary(item.getReasonSummary());
            review.setCorrectionScope(item.getCorrectionScope());
            review.setRectificationDueAt(item.getRectificationDueAt());
        } else {
            CertificationRectificationRequestDTO item = (CertificationRectificationRequestDTO) request;
            review.setConclusionCode("CORRECTION_REQUIRED");
            review.setReasonSummary(item.getReasonSummary());
            review.setCorrectionScope(item.getCorrectionScope());
            review.setRectificationDueAt(item.getRectificationDueAt());
        }
        review.setReviewerAccountId(reviewer);
        review.setCreatedAt(now);
        review.setVersion(0L);
        return review;
    }

    private void appendSubjectTransitions(SubjectCertificationEntity item, String oldEffect, String newEffect,
                                          String oldProcess, String newProcess, Long actor, LocalDateTime now) {
        if (oldEffect == null || !oldEffect.equals(newEffect)) {
            SubjectCertificationStateTransitionEntity transition = new SubjectCertificationStateTransitionEntity();
            transition.setSubjectCertificationId(item.getId());
            transition.setStateDimensionCode("EFFECTIVENESS");
            transition.setFromStateCode(oldEffect);
            transition.setToStateCode(newEffect);
            transition.setReasonCode("CERTIFICATION_PROCESSING");
            transition.setActorAccountId(actor);
            transition.setRequestId(RequestIdContext.current());
            transition.setOccurredAt(now);
            subjectTransitionMapper.insert(transition);
        }
        if (oldProcess == null || !oldProcess.equals(newProcess)) {
            SubjectCertificationStateTransitionEntity transition = new SubjectCertificationStateTransitionEntity();
            transition.setSubjectCertificationId(item.getId());
            transition.setStateDimensionCode("PROCESSING_PROGRESS");
            transition.setFromStateCode(oldProcess);
            transition.setToStateCode(newProcess);
            transition.setReasonCode("CERTIFICATION_PROCESSING");
            transition.setActorAccountId(actor);
            transition.setRequestId(RequestIdContext.current());
            transition.setOccurredAt(now);
            subjectTransitionMapper.insert(transition);
        }
    }

    private void appendQualificationTransitions(QualificationCertificationEntity item, String oldEffect, String newEffect,
                                                String oldProcess, String newProcess, Long actor, LocalDateTime now) {
        if (oldEffect == null || !oldEffect.equals(newEffect)) {
            QualificationCertificationStateTransitionEntity transition = new QualificationCertificationStateTransitionEntity();
            transition.setQualificationCertificationId(item.getId());
            transition.setStateDimensionCode("EFFECTIVENESS");
            transition.setFromStateCode(oldEffect);
            transition.setToStateCode(newEffect);
            transition.setReasonCode("CERTIFICATION_PROCESSING");
            transition.setActorAccountId(actor);
            transition.setRequestId(RequestIdContext.current());
            transition.setOccurredAt(now);
            qualificationTransitionMapper.insert(transition);
        }
        if (oldProcess == null || !oldProcess.equals(newProcess)) {
            QualificationCertificationStateTransitionEntity transition = new QualificationCertificationStateTransitionEntity();
            transition.setQualificationCertificationId(item.getId());
            transition.setStateDimensionCode("PROCESSING_PROGRESS");
            transition.setFromStateCode(oldProcess);
            transition.setToStateCode(newProcess);
            transition.setReasonCode("CERTIFICATION_PROCESSING");
            transition.setActorAccountId(actor);
            transition.setRequestId(RequestIdContext.current());
            transition.setOccurredAt(now);
            qualificationTransitionMapper.insert(transition);
        }
    }

    private void suspendQualification(Long merchantId, SubjectCertificationEntity subject,
                                      Long actor, LocalDateTime now) {
        QualificationCertificationEntity qualification = queryMapper.selectCurrentQualificationForUpdate(merchantId);
        if (qualification == null || "SUBJECT_INVALID_SUSPENDED".equals(qualification.getSubjectApplicabilityGateCode())) {
            return;
        }
        String before = qualification.getSubjectApplicabilityGateCode();
        Long expected = qualification.getVersion();
        qualification.setSubjectApplicabilityGateCode("SUBJECT_INVALID_SUSPENDED");
        qualification.setSubjectGateChangedAt(now);
        qualification.setSubjectGateReasonCode("SUBJECT_CERT_INVALIDATED");
        qualification.setSubjectGateSubjectCertificationVersion(subject.getCertificationVersion());
        qualification.setUpdatedAt(now);
        qualification.setVersion(expected + 1);
        if (queryMapper.updateQualification(qualification, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        appendGateHistory(qualification, subject.getId(), subject.getCertificationVersion(), before, qualification.getSubjectApplicabilityGateCode(),
                "SUBJECT_INVALIDATED", "SUBJECT_CERT_INVALIDATED", actor, "SYSTEM", now, null);
        createReviewerTodo("QUALIFICATION_SUBJECT_RECHECK", "资质主体依赖待重检", "主体认证已失效，资质适用性已暂停。", null,
                qualification.getQualificationCertRef(), actor);
        auditSystem("QUALIFICATION_SUBJECT_GATE_SUSPENDED", "QUALIFICATION", qualification.getQualificationCertRef(),
                "SUBJECT_INVALIDATED", qualification.getQualificationCertRef(), actor);
    }

    private void markQualificationRecheckRequired(Long merchantId, SubjectCertificationEntity subject,
                                                  Long actor, LocalDateTime now) {
        QualificationCertificationEntity qualification = queryMapper.selectCurrentQualificationForUpdate(merchantId);
        if (qualification == null || !"SUBJECT_INVALID_SUSPENDED".equals(qualification.getSubjectApplicabilityGateCode())) {
            return;
        }
        String before = qualification.getSubjectApplicabilityGateCode();
        Long expected = qualification.getVersion();
        qualification.setSubjectApplicabilityGateCode("SUBJECT_RECHECK_REQUIRED");
        qualification.setSubjectGateChangedAt(now);
        qualification.setSubjectGateReasonCode("SUBJECT_CERT_RECOVERED_RECHECK_REQUIRED");
        qualification.setSubjectGateSubjectCertificationVersion(subject.getCertificationVersion());
        qualification.setUpdatedAt(now);
        qualification.setVersion(expected + 1);
        if (queryMapper.updateQualification(qualification, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        appendGateHistory(qualification, subject.getId(), subject.getCertificationVersion(), before, qualification.getSubjectApplicabilityGateCode(),
                "SUBJECT_RECOVERED", "SUBJECT_CERT_RECOVERED_RECHECK_REQUIRED", actor, "SYSTEM", now, null);
        createReviewerTodo("QUALIFICATION_SUBJECT_RECHECK", "资质主体依赖待人工重检", "主体已恢复，资质仍需人工重检。", null,
                qualification.getQualificationCertRef(), actor);
        auditSystem("QUALIFICATION_SUBJECT_GATE_RECHECK_REQUIRED", "QUALIFICATION", qualification.getQualificationCertRef(),
                "SUBJECT_RECOVERED", qualification.getQualificationCertRef(), actor);
    }

    private void appendGateHistory(QualificationCertificationEntity qualification, Long subjectId,
                                   Long subjectVersion, String before,
                                   String after, String trigger, String reason, Long actor, String source,
                                   LocalDateTime now, Long reviewId) {
        QualificationSubjectGateHistoryEntity history = new QualificationSubjectGateHistoryEntity();
        history.setQualificationCertificationId(qualification.getId());
        history.setSubjectCertificationId(subjectId);
        history.setSubjectCertificationVersion(subjectVersion);
        history.setGateBeforeCode(before);
        history.setGateAfterCode(after);
        history.setTriggerCode(trigger);
        history.setReasonCode(reason);
        history.setActorAccountId(actor);
        history.setSourceCode(source);
        history.setOccurredAt(now);
        history.setRequestId(RequestIdContext.current());
        history.setCertificationReviewId(reviewId);
        if (gateHistoryMapper.insert(history) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }

    private CertificationTarget resolveTarget(String submissionRef) {
        if (submissionRef == null || !EXTERNAL_REF.matcher(submissionRef).matches()) {
            throw ApiExceptions.notFound();
        }
        if (submissionRef.startsWith("scert_")) {
            SubjectCertificationEntity subject = queryMapper.selectSubjectByRefForUpdate(submissionRef);
            if (subject == null || !Boolean.TRUE.equals(subject.getCurrentMarker())) {
                throw ApiExceptions.notFound();
            }
            MerchantEntity merchant = merchantMapper.selectById(subject.getMerchantId());
            if (merchant == null) {
                throw ApiExceptions.notFound();
            }
            return CertificationTarget.subject(merchant, subject);
        }
        if (submissionRef.startsWith("qcert_")) {
            QualificationCertificationEntity qualification = queryMapper.selectQualificationByRefForUpdate(submissionRef);
            if (qualification == null || !Boolean.TRUE.equals(qualification.getCurrentMarker())) {
                throw ApiExceptions.notFound();
            }
            MerchantEntity merchant = merchantMapper.selectById(qualification.getMerchantId());
            if (merchant == null) {
                throw ApiExceptions.notFound();
            }
            return CertificationTarget.qualification(merchant, qualification);
        }
        throw ApiExceptions.notFound();
    }

    private AiProcessingTaskEntity findTaskForSubmission(String submissionRef) {
        CertificationTarget target = resolveTarget(submissionRef);
        return aiTaskMapper.selectOne(Wrappers.<AiProcessingTaskEntity>lambdaQuery()
                .eq(target.subject() != null, AiProcessingTaskEntity::getSubjectCertificationId,
                        target.subject() == null ? null : target.subject().getId())
                .eq(target.qualification() != null, AiProcessingTaskEntity::getQualificationCertificationId,
                        target.qualification() == null ? null : target.qualification().getId())
                .orderByDesc(AiProcessingTaskEntity::getId).last("LIMIT 1"));
    }

    private MerchantEntity requireOwnedMerchant(SecurityPrincipal principal, String merchantRef, boolean lock) {
        MerchantEntity merchant = lock ? queryMapper.selectMerchantByAccountForUpdate(principal.accountId())
                : queryMapper.selectMerchantByRef(merchantRef);
        if (merchant == null || !merchant.getMerchantRef().equals(merchantRef)
                || !merchant.getAccountId().equals(principal.accountId())) {
            throw ApiExceptions.notFound();
        }
        return merchant;
    }

    private ScopeGuard.RoleContext requireRole(SecurityPrincipal principal, String expectedRole) {
        if (principal == null) {
            throw ApiExceptions.unauthenticated();
        }
        ScopeGuard.RoleContext role = scopeGuard.resolveApprovedRole(principal.accountId());
        if (!expectedRole.equals(role.roleCode())) {
            throw ApiExceptions.forbidden();
        }
        return role;
    }

    private ScopeGuard.RoleContext requireAnyRole(SecurityPrincipal principal, Set<String> expectedRoles) {
        if (principal == null) {
            throw ApiExceptions.unauthenticated();
        }
        ScopeGuard.RoleContext role = scopeGuard.resolveApprovedRole(principal.accountId());
        if (!expectedRoles.contains(role.roleCode())) {
            throw ApiExceptions.forbidden();
        }
        return role;
    }

    private void requireReviewerDuty(SecurityPrincipal principal, String resourceRef) {
        if (!queryMapper.existsActiveReviewerDuty(principal.accountId(), resourceRef)) {
            throw ApiExceptions.notFound();
        }
    }

    private void appendRegistrationHistory(MerchantEntity merchant, String from, String to, String reason,
                                           Long actor, IdempotencyGuard.Decision decision) {
        MerchantRegistrationHistoryEntity history = new MerchantRegistrationHistoryEntity();
        history.setMerchantId(merchant.getId());
        history.setFromStatusCode(from);
        history.setToStatusCode(to);
        history.setEventReasonCode(reason);
        history.setActorAccountId(actor);
        history.setRequestId(RequestIdContext.current());
        history.setRequestFingerprint(decision.requestFingerprint());
        history.setOccurredAt(LocalDateTime.now());
        if (registrationHistoryMapper.insert(history) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }

    private void createReviewerTodo(String type, String title, String summary, LocalDateTime dueAt,
                                    String resourceRef, Long sourceAccountId) {
        Long reviewer = queryMapper.selectReviewerAccountId(LocalDateTime.now());
        if (reviewer == null) {
            throw ApiExceptions.requiredTodoUnavailable();
        }
        todoService.createRequired(new TodoService.TodoCommand(reviewer, null, null,
                "MERCHANT_CERTIFICATION:" + type + ":" + resourceRef,
                type, title, trim(summary, 500), dueAt));
    }

    private void audit(SecurityPrincipal principal, String role, String action, String targetType, String targetRef,
                       String result, String reason, IdempotencyGuard.Decision decision, String resourceRef) {
        requiredAuditService.record(new AuditEvent(refGenerator.generate("evt"), "HUMAN", principal.accountId(), role,
                null, null, action, targetType, targetRef, result, reason, null,
                decision.scope(), decision.keyHash(), decision.requestFingerprint(), targetType, resourceRef, LocalDateTime.now()));
    }

    private void auditSystem(String action, String targetType, String targetRef, String reason, String resourceRef, Long actor) {
        requiredAuditService.record(new AuditEvent(refGenerator.generate("evt"), "SYSTEM", actor, null,
                null, null, action, targetType, targetRef, "SUCCESS", reason, null,
                null, null, null, targetType, resourceRef, LocalDateTime.now()));
    }

    private void notifyAfterCommit(Long recipient, String eventKey, String title, String summary, String resourceRef) {
        postCommitSupportService.schedule(new PostCommitSupportService.CommittedEvent(eventKey,
                List.of(new NoticeService.NotificationCommand(recipient, null, null, eventKey,
                        "MERCHANT_CERTIFICATION", title, trim(summary, 500), null)), null, null));
    }

    private MerchantCertificationViews.MerchantRegistrationVO toRegistration(MerchantEntity item) {
        MerchantCertificationViews.MerchantRegistrationVO vo = new MerchantCertificationViews.MerchantRegistrationVO();
        vo.setMerchantRef(item.getMerchantRef());
        vo.setMerchantTypeCode(item.getMerchantTypeCode());
        vo.setRegistrationStatusCode(item.getRegistrationStatusCode());
        vo.setVersion(item.getVersion());
        vo.setRegistrationCompletedAt(item.getRegistrationCompletedAt());
        return vo;
    }

    private MerchantCertificationViews.CertificationCurrentVO toCurrent(SubjectCertificationEntity item, boolean ignored) {
        MerchantCertificationViews.CertificationCurrentVO vo = new MerchantCertificationViews.CertificationCurrentVO();
        vo.setSubmissionRef(item.getSubjectCertRef());
        vo.setCertificationTypeCode("SUBJECT");
        vo.setCertificationVersion(item.getCertificationVersion());
        vo.setCurrentEffectStatusCode(item.getCurrentEffectStatusCode());
        vo.setProcessKindCode(item.getProcessKindCode());
        vo.setProcessStatusCode(item.getProcessStatusCode());
        vo.setDecisionCode(item.getDecisionCode());
        vo.setEffectiveAt(item.getEffectiveAt());
        vo.setExpiresAt(item.getExpiresAt());
        vo.setVersion(item.getVersion());
        return vo;
    }

    private MerchantCertificationViews.CertificationCurrentVO toCurrent(QualificationCertificationEntity item) {
        MerchantCertificationViews.CertificationCurrentVO vo = new MerchantCertificationViews.CertificationCurrentVO();
        vo.setSubmissionRef(item.getQualificationCertRef());
        vo.setCertificationTypeCode("QUALIFICATION");
        vo.setCertificationVersion(item.getCertificationVersion());
        vo.setCurrentEffectStatusCode(item.getCurrentEffectStatusCode());
        vo.setProcessKindCode(item.getProcessKindCode());
        vo.setProcessStatusCode(item.getProcessStatusCode());
        vo.setDecisionCode(item.getDecisionCode());
        vo.setSubjectApplicabilityGateCode(item.getSubjectApplicabilityGateCode());
        vo.setQualificationUsable("APPROVED_VALID".equals(item.getCurrentEffectStatusCode())
                && "CLEAR".equals(item.getSubjectApplicabilityGateCode()));
        vo.setEffectiveAt(item.getEffectiveAt());
        vo.setExpiresAt(item.getExpiresAt());
        vo.setVersion(item.getVersion());
        return vo;
    }

    private MerchantCertificationViews.CertificationCurrentVO toCurrent(CertificationTarget target) {
        return target.subject() == null ? toCurrent(target.qualification()) : toCurrent(target.subject(), false);
    }

    private MerchantCertificationViews.AiTaskVO toAiTask(AiProcessingTaskEntity task) {
        MerchantCertificationViews.AiTaskVO vo = new MerchantCertificationViews.AiTaskVO();
        vo.setTaskRef(task.getTaskRef());
        if (task.getSubjectCertificationId() != null) {
            SubjectCertificationEntity subject = subjectMapper.selectById(task.getSubjectCertificationId());
            if (subject != null) {
                vo.setSubmissionRef(subject.getSubjectCertRef());
            }
        } else if (task.getQualificationCertificationId() != null) {
            QualificationCertificationEntity qualification = qualificationMapper.selectById(
                    task.getQualificationCertificationId());
            if (qualification != null) {
                vo.setSubmissionRef(qualification.getQualificationCertRef());
            }
        }
        vo.setTaskTypeCode(task.getTaskTypeCode());
        vo.setTaskStatusCode(task.getTaskStatusCode());
        vo.setFailureReason(task.getFailureReason());
        vo.setCreatedAt(task.getCreatedAt());
        vo.setCompletedAt(task.getCompletedAt());
        List<AiAssistanceResultEntity> results = aiResultMapper.selectList(
                Wrappers.<AiAssistanceResultEntity>lambdaQuery()
                        .eq(AiAssistanceResultEntity::getAiProcessingTaskId, task.getId())
                        .orderByDesc(AiAssistanceResultEntity::getGeneratedAt)
                        .orderByDesc(AiAssistanceResultEntity::getId)
                        .last("LIMIT 1"));
        if (!results.isEmpty()) {
            AiAssistanceResultEntity result = results.get(0);
            vo.setProviderCode(result.getProviderCode());
            vo.setCandidateResultJson(result.getCandidateResultJson());
            vo.setConfidence(result.getConfidence());
            vo.setUncertaintySummary(result.getUncertaintySummary());
            vo.setConflictSummary(result.getConflictSummary());
            vo.setRiskSummary(result.getRiskSummary());
            vo.setUnverified(result.getUnverified());
            vo.setUnofficialSimulation(result.getUnofficialSimulation());
        }
        return vo;
    }

    private String trim(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private record CertificationMaterialPlan(List<CertificationMaterialRequestDTO> materials) {
    }

    private record CertificationTarget(MerchantEntity merchant, SubjectCertificationEntity subject,
                                        QualificationCertificationEntity qualification) {
        private static CertificationTarget subject(MerchantEntity merchant, SubjectCertificationEntity subject) {
            return new CertificationTarget(merchant, subject, null);
        }

        private static CertificationTarget qualification(MerchantEntity merchant, QualificationCertificationEntity qualification) {
            return new CertificationTarget(merchant, null, qualification);
        }

        private String merchantRef() {
            return merchant.getMerchantRef();
        }

        private Long merchantId() {
            return merchant.getId();
        }

        private Long certificationVersion() {
            return subject == null ? qualification.getCertificationVersion() : subject.getCertificationVersion();
        }

        private Long version() {
            return subject == null ? qualification.getVersion() : subject.getVersion();
        }

        private String currentEffect() {
            return subject == null ? qualification.getCurrentEffectStatusCode() : subject.getCurrentEffectStatusCode();
        }

        private String processKind() {
            return subject == null ? qualification.getProcessKindCode() : subject.getProcessKindCode();
        }

        private String originProcessKind() {
            String origin = subject == null ? qualification.getOriginProcessKindCode()
                    : subject.getOriginProcessKindCode();
            return origin == null ? processKind() : origin;
        }

        private String processStatus() {
            return subject == null ? qualification.getProcessStatusCode() : subject.getProcessStatusCode();
        }

        private Long subjectCertificationId() {
            return subject == null ? null : subject.getId();
        }
    }
}
