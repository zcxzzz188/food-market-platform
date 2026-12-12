package com.zcx.service.merchant.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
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
import com.zcx.domain.dto.merchant.MerchantOnboardingSubmitRequestDTO;
import com.zcx.domain.dto.merchant.MerchantQueryDTO;
import com.zcx.domain.dto.merchant.MerchantRegistrationRequestDTO;
import com.zcx.domain.dto.merchant.MerchantTodoHandoverRequestDTO;
import com.zcx.domain.dto.merchant.OnboardingOcrPrefillRequestDTO;
import com.zcx.domain.dto.merchant.ProfileCorrectionRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchAssignRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchReportDisputeRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchReviewDecisionRequestDTO;
import com.zcx.domain.entity.notice.TodoItem;
import com.zcx.domain.query.merchant.ActiveReviewerRecord;
import com.zcx.mapper.notice.TodoItemMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import com.zcx.domain.query.merchant.MerchantMaterialFileRecord;
import com.zcx.domain.query.merchant.MerchantSummaryRecord;
import com.zcx.domain.entity.file.CertificationMaterialFileLinkEntity;
import com.zcx.domain.entity.file.FileMetadataEntity;
import com.zcx.domain.entity.merchant.AiAssistanceResultEntity;
import com.zcx.domain.entity.merchant.AiTaskInputEntity;
import com.zcx.domain.entity.merchant.AiProcessingTaskEntity;
import com.zcx.domain.entity.merchant.CertificationMaterialEntity;
import com.zcx.domain.entity.merchant.CertificationReviewEntity;
import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.domain.entity.merchant.MerchantCertificationEntity;
import com.zcx.domain.entity.merchant.MerchantCertificationStateTransitionEntity;
import com.zcx.domain.entity.merchant.MaterialStructuredFieldEntity;
import com.zcx.domain.vo.merchant.MerchantCertificationViews;
import com.zcx.mapper.merchant.AiAssistanceResultMapper;
import com.zcx.mapper.file.CertificationMaterialFileLinkMapper;
import com.zcx.mapper.file.FileMetadataMapper;
import com.zcx.mapper.merchant.AiProcessingTaskMapper;
import com.zcx.mapper.merchant.AiTaskInputMapper;
import com.zcx.mapper.merchant.CertificationMaterialMapper;
import com.zcx.mapper.merchant.CertificationReviewMapper;
import com.zcx.mapper.merchant.MaterialStructuredFieldMapper;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.mapper.merchant.MerchantMapper;
import com.zcx.mapper.merchant.MerchantCertificationMapper;
import com.zcx.mapper.merchant.MerchantCertificationStateTransitionMapper;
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
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@Lazy
public class MerchantCertificationServiceImpl implements MerchantCertificationService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern EXTERNAL_REF = Pattern.compile("^(mer|scert|qcert|mat|ai|review)_[0-9a-f]{32}$");
    private static final Set<String> STRICT_IDENTIFIER_COMPARISON_KEYS = Set.of("document_number");
    private static final List<String> COMMON_REJECTION_REASONS = List.of(
            "营业执照原件模糊、反光或四角裁切不全，请重新拍摄清晰完整件",
            "食品经营许可证/备案信息与填报内容不一致，请核对证照编号与经营范围",
            "证照已超出有效期限或临近过期，请提供当前有效证件",
            "营业执照经营范围未涵盖食品/餐饮相关经营项目",
            "委托经办缺少有效经办授权证明文件，请补充上传",
            "浙江食品摊贩登记卡核准地点、时段或经营项目不清晰，请补充核对说明");
    private static final Set<String> ALLOWED_STRUCTURED_FIELDS = Set.of(
            "FS_NAME_SUMMARY", "FS_IDENTITY_CODE_SUMMARY", "FS_LEGAL_REPRESENTATIVE_SUMMARY",
            "FS_OPERATOR_SUMMARY", "FS_ADDRESS_SUMMARY", "FS_REGISTRATION_STATUS",
            "FS_BUSINESS_SCOPE_SUMMARY", "FS_ISSUING_AUTHORITY_SUMMARY",
            "FS_AGENCY_RELATION_SUMMARY", "FS_AGENCY_TERM_SUMMARY",
            "VS_IDENTITY_CHECK_RESULT", "VS_HOLDER_SUMMARY", "VS_AGENCY_RELATION_SUMMARY",
            "FQ_FOOD_LICENSE_SUMMARY", "FQ_PREPACKAGED_FOOD_FILING_SUMMARY",
            "FQ_OTHER_PERMIT_SUMMARY", "FQ_MINIMUM_QUALIFICATION_SUMMARY", "FQ_EXEMPTION_REASON",
            "FQ_LICENSE_SUMMARY", "FQ_REGISTRATION_SUMMARY", "FQ_MINIMUM_SUMMARY",
            "FQ_LICENSE_NUMBER_SUMMARY", "FQ_VALIDITY_SUMMARY", "FQ_ISSUING_AUTHORITY_SUMMARY",
            "FQ_BUSINESS_SCOPE_SUMMARY",
            "VQ_REGISTRATION_CARD_SUMMARY", "VQ_LOCATION_TIME_JURISDICTION_SUMMARY",
            "VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY", "VQ_HOLDER_SUMMARY",
            "VQ_DOCUMENT_NUMBER_SUMMARY", "VQ_ISSUING_AUTHORITY_SUMMARY");
    private static final Set<String> FIXED_SUBJECT = Set.of("MAT-FS-001", "MAT-FS-002", "MAT-FS-003", "MAT-FS-004");
    private static final Set<String> FIXED_QUALIFICATION = Set.of("MAT-FQ-001", "MAT-FQ-002", "MAT-FQ-003", "MAT-FQ-004");
    private static final Set<String> FIXED_QUALIFICATION_LICENSES = Set.of("MAT-FQ-001", "MAT-FQ-002", "MAT-FQ-003");
    private static final Set<String> NO_LICENSE_MARKERS = Set.of(
            "NOT_APPLICABLE:MAT-FQ-001", "NOT_APPLICABLE:MAT-FQ-002", "NOT_APPLICABLE:MAT-FQ-003");
    private static final String MINIMUM_QUALIFICATION_SUMMARY_FIELD = "FQ_MINIMUM_QUALIFICATION_SUMMARY";
    private static final Set<String> STALL_QUALIFICATION = Set.of("MAT-VQ-001", "MAT-VQ-002", "MAT-VQ-003");

    private final ScopeGuard scopeGuard;
    private final IdempotencyGuard idempotencyGuard;
    private final ExternalRefGenerator refGenerator;
    private final MerchantMapper merchantMapper;
    private final MerchantCertificationMapper certificationMapper;
    private final MerchantCertificationStateTransitionMapper certificationTransitionMapper;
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
    private final ObjectProvider<TodoItemMapper> todoItemMapperProvider;
    private final PostCommitSupportService postCommitSupportService;
    private final CertificationMaterialFileLinkMapper fileLinkMapper;
    private final FileMetadataMapper fileMetadataMapper;
    private final CertificateAiClient certificateAiClient;
    private final TransactionTemplate aiTransaction;
    private final String objectBucket;

    public MerchantCertificationServiceImpl(ScopeGuard scopeGuard,
                                            IdempotencyGuard idempotencyGuard,
                                            ExternalRefGenerator refGenerator,
                                            MerchantMapper merchantMapper,
                                            MerchantCertificationMapper certificationMapper,
                                            MerchantCertificationStateTransitionMapper certificationTransitionMapper,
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
                                            PostCommitSupportService postCommitSupportService,
                                            CertificationMaterialFileLinkMapper fileLinkMapper,
                                            FileMetadataMapper fileMetadataMapper,
                                            CertificateAiClient certificateAiClient,
                                            PlatformTransactionManager transactionManager,
                                            @Value("${app.object-storage.bucket:food-market-platform-private}") String objectBucket) {
        this(scopeGuard, idempotencyGuard, refGenerator, merchantMapper,
                certificationMapper, certificationTransitionMapper,
                materialMapper, structuredFieldMapper, reviewMapper, aiTaskMapper,
                aiTaskInputMapper, aiResultMapper, queryMapper, certificationFileService, requiredAuditService,
                todoService, null, postCommitSupportService, fileLinkMapper, fileMetadataMapper,
                certificateAiClient, transactionManager, objectBucket);
    }

    @Autowired
    public MerchantCertificationServiceImpl(ScopeGuard scopeGuard,
                                            IdempotencyGuard idempotencyGuard,
                                            ExternalRefGenerator refGenerator,
                                            MerchantMapper merchantMapper,
                                            MerchantCertificationMapper certificationMapper,
                                            MerchantCertificationStateTransitionMapper certificationTransitionMapper,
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
                                            ObjectProvider<TodoItemMapper> todoItemMapperProvider,
                                            PostCommitSupportService postCommitSupportService,
                                            CertificationMaterialFileLinkMapper fileLinkMapper,
                                            FileMetadataMapper fileMetadataMapper,
                                            CertificateAiClient certificateAiClient,
                                            PlatformTransactionManager transactionManager,
                                            @Value("${app.object-storage.bucket:food-market-platform-private}") String objectBucket) {
        this.scopeGuard = scopeGuard;
        this.idempotencyGuard = idempotencyGuard;
        this.refGenerator = refGenerator;
        this.merchantMapper = merchantMapper;
        this.certificationMapper = certificationMapper;
        this.certificationTransitionMapper = certificationTransitionMapper;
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
        this.todoItemMapperProvider = todoItemMapperProvider;
        this.postCommitSupportService = postCommitSupportService;
        this.fileLinkMapper = fileLinkMapper;
        this.fileMetadataMapper = fileMetadataMapper;
        this.certificateAiClient = certificateAiClient;
        this.aiTransaction = new TransactionTemplate(transactionManager);
        this.objectBucket = objectBucket;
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
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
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
        appendRegistrationAudit(merchant, null, "IN_PROGRESS", "REGISTRATION_SUBMITTED", principal.accountId(), decision);
        Long adminAccountId = createPlatformAdminTodo("MERCHANT_REGISTRATION_REVIEW", "商户注册待核验",
                "请核验商户注册信息。", null, merchant.getMerchantRef(), null);
        audit(principal, RoleCodes.FOOD_MERCHANT, "MERCHANT_REGISTERED", "MERCHANT", merchant.getMerchantRef(),
                "SUCCESS", "REGISTRATION_SUBMITTED", decision, merchant.getMerchantRef());
        postCommitSupportService.schedule(new PostCommitSupportService.CommittedEvent(
                "MERCHANT_REGISTERED:" + merchant.getMerchantRef(),
                List.of(
                        new NoticeService.NotificationCommand(principal.accountId(), null, null,
                                "MERCHANT_REGISTERED:" + merchant.getMerchantRef(), "MERCHANT_CERTIFICATION",
                                "商户注册已提交", "注册信息已提交平台核验。", principal.accountId()),
                        new NoticeService.NotificationCommand(adminAccountId, null, null,
                                "MERCHANT_REGISTRATION_REVIEW:" + merchant.getMerchantRef(), "MERCHANT_CERTIFICATION",
                                "新商户注册待核验", "有新商户提交平台注册，请及时核验确认。", principal.accountId())),
                null, null));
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
        merchant.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
        merchant.setVersion(merchant.getVersion() + 1);
        if (queryMapper.updateMerchant(merchant, request.getExpectedVersion()) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        appendRegistrationAudit(merchant, oldStatus, merchant.getRegistrationStatusCode(),
                "PROFILE_CORRECTION_REQUESTED", principal.accountId(), decision);
        Long adminAccountId = createPlatformAdminTodo("MERCHANT_PROFILE_CORRECTION", "商户资料待补正核验",
                request.getCorrectionReason(), null, merchant.getMerchantRef(), merchant.getVersion());
        audit(principal, RoleCodes.FOOD_MERCHANT, "MERCHANT_PROFILE_CORRECTION_REQUESTED", "MERCHANT", merchantRef,
                "SUCCESS", "PROFILE_CORRECTION_REQUESTED", decision, merchantRef);
        notifyAfterCommit(adminAccountId,
                "MERCHANT_PROFILE_CORRECTION:" + merchantRef + ":v" + merchant.getVersion(),
                "商户资料更正待核验", request.getCorrectionReason(), merchantRef);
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
        MerchantCertificationEntity currentSubject = queryMapper.selectCurrentSubjectForUpdate(merchant.getId());
        MerchantCertificationEntity currentQualification = queryMapper.selectCurrentQualificationForUpdate(merchant.getId());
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
            if (currentSubject == null || !"APPROVED_VALID".equals(currentSubject.getCurrentEffectStatusCode())
                    || !validPeriod(currentSubject.getEffectiveAt(), currentSubject.getExpiresAt(), LocalDateTime.now(ZoneOffset.UTC))) {
                throw ApiExceptions.businessPrecondition("SUBJECT_CERT_NOT_EFFECTIVE");
            }
            if (currentQualification != null && !"CLEAR".equals(currentQualification.getSubjectApplicabilityGateCode())) {
                throw ApiExceptions.businessPrecondition("SUBJECT_CERT_NOT_EFFECTIVE");
            }
        }
        CertificationMaterialPlan plan = validateMaterials(merchant.getMerchantTypeCode(), subject,
                request.getAgencyProofRequired(), request.getMaterials());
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
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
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
            MerchantCertificationEntity certification = new MerchantCertificationEntity("SUBJECT");
            certification.setCertificationRef(refGenerator.generate("scert"));
            certification.setMerchantId(merchant.getId());
            certification.setCertificationVersion(certificationVersion);
            certification.setCurrentMarker(true);
            certification.setCurrentEffectStatusCode(currentEffect);
            certification.setProcessKindCode(requestedKind);
            certification.setOriginProcessKindCode(originProcessKind);
            certification.setProcessStatusCode("IN_REVIEW");
            if ("APPROVED_VALID".equals(currentEffect) && currentSubject != null) {
                certification.setEffectiveAt(currentSubject.getEffectiveAt());
                certification.setExpiresAt(currentSubject.getExpiresAt());
            }
            certification.setCreatedAt(now);
            certification.setUpdatedAt(now);
            certification.setVersion(0L);
            insertSubjectSubmission(certification, currentSubject, plan, request, principal, decision);
            return new ServiceResult<>(toCurrent(certification, true), false);
        }
        MerchantCertificationEntity certification = new MerchantCertificationEntity("QUALIFICATION");
        certification.setCertificationRef(refGenerator.generate("qcert"));
        certification.setMerchantId(merchant.getId());
        certification.setCertificationVersion(certificationVersion);
        certification.setCurrentMarker(true);
        certification.setCurrentEffectStatusCode(currentEffect);
        certification.setProcessKindCode(requestedKind);
        certification.setOriginProcessKindCode(originProcessKind);
        certification.setProcessStatusCode("IN_REVIEW");
        certification.setSubjectApplicabilityGateCode("CLEAR");
        if ("APPROVED_VALID".equals(currentEffect) && currentQualification != null) {
            certification.setEffectiveAt(currentQualification.getEffectiveAt());
            certification.setExpiresAt(currentQualification.getExpiresAt());
        }
        certification.setCreatedAt(now);
        certification.setUpdatedAt(now);
        certification.setVersion(0L);
        insertQualificationSubmission(certification, currentQualification, plan, request, principal, decision);
        return new ServiceResult<>(toCurrent(certification), false);
    }

    @Override
    public ServiceResult<MerchantCertificationViews.AiTaskVO> createAiTask(
            SecurityPrincipal principal, String submissionRef, AiTaskCreateRequestDTO request, String idempotencyKey) {
        return createAiTaskInternal(principal, submissionRef, request, idempotencyKey, true);
    }

    private ServiceResult<MerchantCertificationViews.AiTaskVO> createAiTaskInternal(
            SecurityPrincipal principal, String submissionRef, AiTaskCreateRequestDTO request,
            String idempotencyKey, boolean notifyMerchant) {
        PreparedAiTask prepared = aiTransaction.execute(status -> prepareAiTask(principal, submissionRef, request, idempotencyKey));
        if (prepared.replayed()) {
            return new ServiceResult<>(toAiTask(prepared.task()), true);
        }
        // HTTP 在任务、输入快照与人工待办提交后执行，不持有认证行锁等待 OCR/LLM。
        CertificateAiClient.Outcome outcome = "NON_OFFICIAL_SIMULATION".equals(prepared.task().getTaskTypeCode())
                ? new CertificateAiClient.Outcome("FAILED", "LOCAL_UNVERIFIED_FALLBACK", "{}",
                        java.math.BigDecimal.ZERO, "非官方模拟辅助，已转人工；未经官方验真。", true)
                : certificateAiClient.verify(prepared.merchant().getMerchantRef(), submissionRef, prepared.inputs());
        return aiTransaction.execute(status -> completeAiTask(prepared, outcome, notifyMerchant));
    }

    private PreparedAiTask prepareAiTask(SecurityPrincipal principal, String submissionRef,
                                         AiTaskCreateRequestDTO request, String idempotencyKey) {
        requireRole(principal, RoleCodes.FOOD_MERCHANT);
        if (!EXTERNAL_REF.matcher(submissionRef).matches()) {
            throw ApiExceptions.notFound();
        }
        CertificationTarget target = resolveTarget(submissionRef);
        MerchantEntity merchant = requireOwnedMerchant(principal, target.merchantRef(), true);
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:ai-task:" + submissionRef + ":" + principal.accountId(), idempotencyKey, request);
        if (decision.replayed()) {
            AiProcessingTaskEntity existing = aiTaskMapper.selectOne(Wrappers.<AiProcessingTaskEntity>lambdaQuery()
                    .eq(AiProcessingTaskEntity::getTaskRef, decision.previous().getResultResourceRef()));
            if (existing == null) {
                throw ApiExceptions.concurrencyConflict();
            }
            return new PreparedAiTask(existing, merchant, List.of(), true);
        }
        List<CertificationMaterialEntity> materials = target.subject() != null
                ? queryMapper.selectMaterialsBySubject(target.subject().getId())
                : queryMapper.selectMaterialsByQualification(target.qualification().getId());
        if (materials.isEmpty()) {
            throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        AiProcessingTaskEntity task = new AiProcessingTaskEntity();
        task.setTaskRef(refGenerator.generate("ai"));
        task.setCertificationId(target.subject() != null ? target.subject().getId() : target.qualification().getId());
        task.setCertificationVersion(target.certificationVersion());
        task.setTaskTypeCode(request.getTaskTypeCode());
        task.setTaskStatusCode("RUNNING");
        task.setCreatedByAccountId(principal.accountId());
        task.setStartedAt(now);
        task.setCreatedAt(now);
        task.setUpdatedAt(now);
        task.setVersion(0L);
        if (aiTaskMapper.insert(task) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        List<CertificateAiClient.Input> inputs = new ArrayList<>();
        for (CertificationMaterialEntity material : materials) {
            String certificateType = switch (material.getMaterialCode()) {
                case "MAT-FS-001", "MAT-FS-003" -> "BUSINESS_LICENSE";
                case "MAT-FQ-001" -> "FOOD_BUSINESS_LICENSE";
                default -> null;
            };
            if (certificateType == null) {
                continue;
            }
            List<FileMetadataEntity> files = new ArrayList<>();
            for (CertificationMaterialFileLinkEntity link : fileLinkMapper.selectList(
                    Wrappers.<CertificationMaterialFileLinkEntity>lambdaQuery()
                            .eq(CertificationMaterialFileLinkEntity::getMerchantMaterialId, material.getId())
                            .orderByAsc(CertificationMaterialFileLinkEntity::getId))) {
                FileMetadataEntity file = fileMetadataMapper.selectById(link.getFileMetadataId());
                if (file == null || !merchant.getAccountId().equals(file.getOwnerAccountId())
                        || !Set.of("BOUND", "ACCESSIBLE").contains(file.getLifecycleStatusCode())
                        || file.getObjectRef() == null || !file.getObjectRef().matches("obj_[0-9a-f]{32}")
                        || !file.getObjectRef().equals(file.getObjectKey())) {
                    throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED");
                }
                files.add(file);
                inputs.add(new CertificateAiClient.Input(material.getMaterialRef(), certificateType,
                        "s3://" + objectBucket + "/" + file.getObjectRef(), file.getObjectSha256()));
            }
            if (files.isEmpty()) {
                continue;
            }
            AiTaskInputEntity input = new AiTaskInputEntity();
            input.setAiProcessingTaskId(task.getId());
            input.setMerchantMaterialId(material.getId());
            input.setCreatedAt(now);
            if (aiTaskInputMapper.insert(input) != 1) {
                throw ApiExceptions.dependencyUnavailable();
            }
            requiredAuditService.record(new AuditEvent(refGenerator.generate("evt"), "HUMAN", principal.accountId(),
                    RoleCodes.FOOD_MERCHANT, null, null, "MATERIAL_AI_ACCESS", "CERTIFICATION_MATERIAL",
                    material.getMaterialRef(), "SUCCESS", "CONTROLLED_CERTIFICATE_INPUT", null,
                    null, null, null, "AI_TASK", task.getTaskRef(), now));
        }
        createReviewerTodo("AI_TASK_MANUAL_FOLLOW_UP", "AI 辅助任务待人工核对",
                "AI 仅辅助且未官方验真，人工认证可独立继续。", null, task.getTaskRef(), principal.accountId());
        audit(principal, RoleCodes.FOOD_MERCHANT, "AI_TASK_CREATED", "AI_TASK", task.getTaskRef(),
                "SUCCESS", "AI_ASSISTANCE_REQUESTED", decision, task.getTaskRef());
        return new PreparedAiTask(task, merchant, inputs, false);
    }

    private ServiceResult<MerchantCertificationViews.AiTaskVO> completeAiTask(
            PreparedAiTask prepared, CertificateAiClient.Outcome outcome, boolean notifyMerchant) {
        AiProcessingTaskEntity task = prepared.task();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (aiTaskMapper.update(null, Wrappers.<AiProcessingTaskEntity>lambdaUpdate()
                .eq(AiProcessingTaskEntity::getId, task.getId()).eq(AiProcessingTaskEntity::getVersion, 0L)
                .eq(AiProcessingTaskEntity::getTaskStatusCode, "RUNNING")
                .set(AiProcessingTaskEntity::getTaskStatusCode, outcome.state())
                .set(AiProcessingTaskEntity::getCompletedAt, now).set(AiProcessingTaskEntity::getUpdatedAt, now)
                .set(AiProcessingTaskEntity::getFailureReason, outcome.reason())
                .set(AiProcessingTaskEntity::getVersion, 1L)) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        AiAssistanceResultEntity result = new AiAssistanceResultEntity();
        result.setAiProcessingTaskId(task.getId());
        result.setProviderCode(outcome.provider());
        result.setCandidateResultJson(outcome.candidateJson());
        result.setConfidence(outcome.confidence());
        result.setFailureReason(outcome.reason());
        result.setUnverified(true);
        result.setUnofficialSimulation(outcome.unofficialSimulation());
        result.setGeneratedAt(now);
        if (aiResultMapper.insert(result) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        requiredAuditService.record(new AuditEvent(refGenerator.generate("evt"), "AI", null, null, null, null,
                "AI_TASK_COMPLETED", "AI_TASK", task.getTaskRef(), "SUCCESS", outcome.state(), null,
                null, null, null, "AI_TASK", task.getTaskRef(), now));
        if (notifyMerchant) {
            notifyAfterCommit(prepared.merchant().getAccountId(), "AI_TASK_CREATED:" + task.getTaskRef(), "AI 辅助任务待人工核对",
                    outcome.reason(), task.getTaskRef());
        }
        return new ServiceResult<>(toAiTask(aiTaskMapper.selectById(task.getId())), false);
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
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "certification:review:" + submissionRef + ":" + principal.accountId(), idempotencyKey, request);
        if (decision.replayed()) {
            return new ServiceResult<>(toCurrent(target), true);
        }
        requireReviewable(target);
        requireReviewerDuty(principal, submissionRef);
        applyStageReviewDecision(principal, target, submissionRef, request, decision, LocalDateTime.now(ZoneOffset.UTC));
        return new ServiceResult<>(toCurrent(target), false);
    }

    private void applyStageReviewDecision(SecurityPrincipal principal, CertificationTarget target,
                                          String submissionRef, CertificationReviewRequestDTO request,
                                          IdempotencyGuard.Decision decision, LocalDateTime now) {
        Long expectedVersion = request.getExpectedVersion();
        if (!expectedVersion.equals(target.version())) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (target.qualification() != null && "SUBJECT_INVALID_SUSPENDED".equals(target.qualification().getSubjectApplicabilityGateCode())) {
            throw ApiExceptions.businessPrecondition("SUBJECT_CERT_NOT_EFFECTIVE");
        }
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
            MerchantCertificationEntity currentSubject = queryMapper.selectCurrentSubjectForUpdate(target.merchantId());
            if (currentSubject == null || !"APPROVED_VALID".equals(currentSubject.getCurrentEffectStatusCode())
                    || !validPeriod(currentSubject.getEffectiveAt(), currentSubject.getExpiresAt(), now)) {
                throw ApiExceptions.businessPrecondition("SUBJECT_CERT_NOT_EFFECTIVE");
            }
            confirmQualificationMinimumSummary(target.qualification(), principal.accountId(), now, request);
        }
        if (target.subject() != null) {
            MerchantCertificationEntity item = target.subject();
            if ("APPROVED".equals(request.getConclusionCode())
                    && "FOOD_STALL".equals(merchantMapper.selectById(item.getMerchantId()).getMerchantTypeCode())) {
                confirmStallSubjectIdentity(item, principal.accountId(), now);
            }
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
            MerchantCertificationEntity item = target.qualification();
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
                MerchantCertificationEntity subject = queryMapper.selectCurrentSubjectForUpdate(item.getMerchantId());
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
            createMerchantTodo(target.merchant().getAccountId(), "CERTIFICATION_RECTIFICATION", "认证材料待补正",
                    request.getReasonSummary(), request.getRectificationDueAt(), submissionRef, target.version());
            notifyAfterCommit(target.merchant().getAccountId(),
                    "CERTIFICATION_RECTIFICATION:" + submissionRef + ":v" + target.version(),
                    "认证材料待补正", request.getReasonSummary(), submissionRef);
        } else {
            notifyAfterCommit(target.merchant().getAccountId(),
                    "CERTIFICATION_REVIEWED:" + submissionRef + ":v" + target.version(),
                    "认证人工复核结论已登记", request.getReasonSummary(), submissionRef);
        }
        audit(principal, RoleCodes.PLATFORM_CERT_REVIEWER, "CERTIFICATION_REVIEWED", "CERTIFICATION", submissionRef,
                "SUCCESS", request.getConclusionCode(), decision, submissionRef);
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
                || !request.getRectificationDueAt().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw ApiExceptions.validation("补正截止时间必须晚于当前时间。" );
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        CertificationReviewEntity review = newReview(target, request, principal.accountId(), now);
        reviewMapper.insert(review);
        String oldProcess = target.processStatus();
        if (target.subject() != null) {
            MerchantCertificationEntity item = target.subject();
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
            MerchantCertificationEntity item = target.qualification();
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
        createMerchantTodo(target.merchant().getAccountId(), "CERTIFICATION_RECTIFICATION", "认证材料待补正",
                request.getCorrectionScope(), request.getRectificationDueAt(), submissionRef, target.version());
        notifyAfterCommit(target.merchant().getAccountId(),
                "CERTIFICATION_RECTIFICATION:" + submissionRef + ":v" + target.version(),
                "认证材料待补正", request.getCorrectionScope(), submissionRef);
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
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        task.setTaskStatusCode("CORRECTED");
        task.setUpdatedAt(now);
        task.setVersion(task.getVersion() + 1);
        if (aiTaskMapper.update(null, Wrappers.<AiProcessingTaskEntity>lambdaUpdate()
                .eq(AiProcessingTaskEntity::getId, task.getId())
                .eq(AiProcessingTaskEntity::getVersion, request.getExpectedVersion())
                .set(AiProcessingTaskEntity::getTaskStatusCode, "CORRECTED")
                .set(AiProcessingTaskEntity::getUpdatedAt, now)
                .set(AiProcessingTaskEntity::getVersion, task.getVersion())) != 1) {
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
        return certificationSummary(readCertificationFacts(principal, merchantRef));
    }

    @Override
    @Transactional(rollbackFor = Exception.class, noRollbackFor = com.zcx.common.exception.BusinessException.class)
    public MerchantCertificationViews.CertificationSummaryVO admissionSummary(String merchantRef) {
        MerchantEntity merchant = queryMapper.selectMerchantByRefForUpdate(merchantRef);
        if (merchant == null) {
            throw ApiExceptions.notFound();
        }
        queryMapper.selectCurrentSubjectForUpdate(merchant.getId());
        queryMapper.selectCurrentQualificationForUpdate(merchant.getId());
        return certificationSummary(readCertificationFacts(merchant));
    }

    private MerchantCertificationViews.CertificationSummaryVO certificationSummary(CertificationFacts facts) {
        String merchantRef = facts.merchant().getMerchantRef();
        if (!facts.qualificationUsable()) {
            throw ApiExceptions.businessPrecondition("SUMMARY_NOT_AVAILABLE");
        }
        MerchantCertificationEntity subject = facts.subjectBasis();
        MerchantCertificationEntity qualification = facts.qualificationBasis();
        List<CertificationMaterialEntity> materials = queryMapper.selectMaterialsByQualification(qualification.getId());
        List<Long> materialIds = materials.stream().map(CertificationMaterialEntity::getId).toList();
        Map<String, String> summary = new TreeMap<>();
        if (!materialIds.isEmpty()) {
            for (MaterialStructuredFieldEntity field : structuredFieldMapper.selectList(
                    Wrappers.<MaterialStructuredFieldEntity>lambdaQuery()
                            .in(MaterialStructuredFieldEntity::getMerchantMaterialId, materialIds)
                            .eq(MaterialStructuredFieldEntity::getManuallyConfirmed, true)
                            .in(MaterialStructuredFieldEntity::getFieldCode,
                                    "FQ_MINIMUM_QUALIFICATION_SUMMARY", "FQ_EXEMPTION_REASON", "VQ_LOCATION_TIME_JURISDICTION_SUMMARY",
                                    "VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY"))) {
                summary.put(field.getFieldCode(), field.getFieldValueSummary());
            }
        }
        if (summary.isEmpty()) {
            throw ApiExceptions.businessPrecondition("SUMMARY_NOT_AVAILABLE");
        }
        return new MerchantCertificationViews.CertificationSummaryVO(merchantRef,
                facts.merchant().getMerchantTypeCode(), true,
                new MerchantCertificationViews.CertificationEffectSummaryVO(subject.getCurrentEffectStatusCode(),
                        subject.getCertificationVersion(), subject.getEffectiveAt(), subject.getExpiresAt(),
                        applicableCodes(queryMapper.selectMaterialsBySubject(subject.getId())), Map.of()),
                new MerchantCertificationViews.CertificationEffectSummaryVO(qualification.getCurrentEffectStatusCode(),
                        qualification.getCertificationVersion(), qualification.getEffectiveAt(), qualification.getExpiresAt(),
                        applicableCodes(materials), Map.copyOf(summary)), true, facts.qualification().getSubjectApplicabilityGateCode());
    }

    @Override
    @Transactional(readOnly = true)
    public MerchantCertificationViews.MerchantListVO listMerchants(
            SecurityPrincipal principal, MerchantQueryDTO query) {
        ScopeGuard.RoleContext role = requireAnyRole(principal,
                Set.of(RoleCodes.FOOD_MERCHANT, RoleCodes.PLATFORM_ADMIN, RoleCodes.PLATFORM_CERT_REVIEWER));
        String regStatus = query.getRegistrationStatusCode();
        if (regStatus != null && !regStatus.isBlank()
                && !Set.of("IN_PROGRESS", "CORRECTION_REQUIRED", "IDENTITY_OWNERSHIP_DISPUTED",
                "MERCHANT_TYPE_REVIEW_REQUIRED", "REGISTRATION_COMPLETED", "NOT_ESTABLISHED").contains(regStatus)) {
            throw ApiExceptions.invalidQuery("registrationStatusCode 无效。");
        }
        String procStatus = query.getProcessStatusCode();
        if (procStatus != null && !procStatus.isBlank()
                && !Set.of("IN_REVIEW", "CORRECTION_REQUIRED", "CLOSED").contains(procStatus)) {
            throw ApiExceptions.invalidQuery("processStatusCode 无效。");
        }
        String merchantType = query.getMerchantTypeCode();
        if (merchantType != null && !merchantType.isBlank()
                && !Set.of("FIXED_FOOD_MERCHANT", "FOOD_STALL").contains(merchantType)) {
            throw ApiExceptions.invalidQuery("merchantTypeCode 无效。");
        }
        String sortBy = query.getSortBy();
        if (sortBy != null && !sortBy.isBlank()
                && !Set.of("CREATED_ASC", "CREATED_DESC", "UPDATED_DESC").contains(sortBy)) {
            throw ApiExceptions.invalidQuery("sortBy 无效。");
        }
        Long accountId = RoleCodes.FOOD_MERCHANT.equals(role.roleCode()) ? principal.accountId() : null;
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<MerchantSummaryRecord> rows = queryMapper.listMerchants(
                accountId,
                regStatus == null || regStatus.isBlank() ? null : regStatus,
                procStatus == null || procStatus.isBlank() ? null : procStatus,
                merchantType == null || merchantType.isBlank() ? null : merchantType,
                sortBy == null || sortBy.isBlank() ? null : sortBy);
        PageInfo<MerchantSummaryRecord> page = new PageInfo<>(rows);
        return new MerchantCertificationViews.MerchantListVO(
                rows.stream().map(this::toSummaryItem).toList(),
                page.getTotal(), page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MaterialFileAccess authorizeCertificationFile(
            SecurityPrincipal principal, String merchantRef, String fileRef) {
        ScopeGuard.RoleContext role = requireAnyRole(principal,
                Set.of(RoleCodes.FOOD_MERCHANT, RoleCodes.PLATFORM_CERT_REVIEWER, RoleCodes.PLATFORM_ADMIN));
        MerchantEntity merchant = queryMapper.selectMerchantByRef(merchantRef);
        if (merchant == null || (RoleCodes.FOOD_MERCHANT.equals(role.roleCode())
                && !merchant.getAccountId().equals(principal.accountId()))) {
            throw ApiExceptions.notFound();
        }
        MerchantMaterialFileRecord file = queryMapper.selectAuthorizedMaterialFile(merchant.getId(), fileRef);
        if (file == null || file.getFileRef() == null || file.getObjectMime() == null
                || file.getObjectSizeBytes() == null) {
            throw ApiExceptions.notFound();
        }
        try {
            requiredAuditService.record(new AuditEvent(
                    refGenerator.generate("evt"), "HUMAN", principal.accountId(), role.roleCode(),
                    null, null, "MERCHANT_CERTIFICATION_MATERIAL_ACCESS_AUTHORIZED", "CERTIFICATION_MATERIAL",
                    file.getMaterialRef(), "SUCCESS", "ACCESS_AUDIT_RECORDED", null, null, null, null,
                    "CERTIFICATION_MATERIAL_OBJECT", file.getFileRef(), LocalDateTime.now(ZoneOffset.UTC)));
        } catch (RuntimeException exception) {
            throw ApiExceptions.materialAccessAuditUnavailable();
        }
        return new MaterialFileAccess(file.getFileRef(), file.getObjectMime(), file.getObjectSizeBytes());
    }

    @Override
    @Transactional(readOnly = true)
    public MerchantCertificationViews.CertificationStatusVO queryCertificationStatus(
            SecurityPrincipal principal, String merchantRef) {
        CertificationFacts facts = readCertificationFacts(principal, merchantRef);
        return buildCertificationStatusVO(facts);
    }

    private MerchantCertificationViews.CertificationStatusVO buildCertificationStatusVO(CertificationFacts facts) {
        MerchantCertificationViews.CertificationCurrentVO subject = facts.subject() == null
                ? null : toCurrent(facts.subject(), false);
        if (subject != null) {
            attachLatestReview(subject, facts.subject().getId(), null);
            subject.setMaterials(groupMaterials(queryMapper.selectMaterialFilesBySubject(facts.subject().getId())));
        }
        MerchantCertificationViews.CertificationCurrentVO qualification = facts.qualification() == null
                ? null : toCurrent(facts.qualification());
        if (qualification != null) {
            qualification.setQualificationUsable(facts.qualificationUsable());
            attachLatestReview(qualification, null, facts.qualification().getId());
            qualification.setMaterials(groupMaterials(
                    queryMapper.selectMaterialFilesByQualification(facts.qualification().getId())));
        }
        return new MerchantCertificationViews.CertificationStatusVO(
                facts.merchant().getMerchantRef(),
                facts.merchant().getMerchantTypeCode(),
                facts.merchant().getRegistrationIdentitySummary(),
                facts.merchant().getRegistrationStatusCode(),
                facts.merchant().getVersion(),
                facts.merchant().getDisputeReasonCode(),
                subject, qualification, facts.subjectUsable(), facts.qualificationUsable());
    }

    @Override
    public MerchantCertificationViews.OnboardingOcrPrefillVO ocrPrefillOnboarding(
            SecurityPrincipal principal, OnboardingOcrPrefillRequestDTO request) {
        requireRole(principal, RoleCodes.FOOD_MERCHANT);
        FileMetadataEntity file = fileMetadataMapper.selectOne(
                new QueryWrapper<FileMetadataEntity>()
                        .eq("object_ref", request.getFileRef())
                        .last("LIMIT 1"));
        if (file == null || !principal.accountId().equals(file.getOwnerAccountId())
                || !Set.of("ACCESSIBLE", "BOUND").contains(file.getLifecycleStatusCode())
                || file.getObjectRef() == null || !file.getObjectRef().equals(file.getObjectKey())) {
            throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED");
        }
        MerchantEntity existing = queryMapper.selectMerchantByAccount(principal.accountId());
        if (existing != null && !Set.of("IN_PROGRESS", "CORRECTION_REQUIRED", "REGISTRATION_COMPLETED")
                .contains(existing.getRegistrationStatusCode())) {
            throw ApiExceptions.businessPrecondition("REGISTRATION_NOT_COMPLETED");
        }
        String aiCertType = switch (request.getCertificateType()) {
            case "FOOD_BUSINESS_LICENSE" -> "FOOD_BUSINESS_LICENSE";
            default -> "BUSINESS_LICENSE";
        };
        String trackingMerchantRef = existing != null ? existing.getMerchantRef() : refGenerator.generate("mer");
        String trackingSubmissionRef = "FOOD_BUSINESS_LICENSE".equals(request.getCertificateType())
                ? refGenerator.generate("qcert") : refGenerator.generate("scert");
        CertificateAiClient.Outcome outcome = certificateAiClient.verify(
                trackingMerchantRef,
                trackingSubmissionRef,
                List.of(new CertificateAiClient.Input(
                        "mat_00000000000000000000000000000000",
                        aiCertType,
                        "s3://" + objectBucket + "/" + file.getObjectRef(),
                        file.getObjectSha256())));
        MerchantCertificationViews.OcrPrefilledFieldsVO prefilled = extractPrefilledFields(outcome.candidateJson());
        boolean recognized = hasAnyPrefilledValue(prefilled);
        String notice = recognized
                ? "已根据上传证照自动识别并预填表单，请逐项核对并按证面实际情况修改后提交。"
                : "证照已安全上传，暂未能自动提取清晰字段，请直接核对证面手工填写（不影响正常提交）。";
        aiTransaction.executeWithoutResult(status -> requiredAuditService.record(new AuditEvent(
                refGenerator.generate("evt"), "HUMAN", principal.accountId(), RoleCodes.FOOD_MERCHANT,
                null, null, "MATERIAL_OCR_PREFILL", "FILE_METADATA", file.getObjectRef(),
                "SUCCESS", recognized ? "OCR_PREFILLED" : "OCR_MANUAL_FALLBACK",
                request.getCertificateType(), null, null, null,
                "FILE_METADATA", file.getObjectRef(), LocalDateTime.now(ZoneOffset.UTC))));
        return new MerchantCertificationViews.OnboardingOcrPrefillVO(
                file.getObjectRef(), request.getCertificateType(), recognized, prefilled, notice);
    }

    @Override
    public ServiceResult<MerchantCertificationViews.MerchantOnboardingSubmitVO> submitOnboarding(
            SecurityPrincipal principal, MerchantOnboardingSubmitRequestDTO request, String idempotencyKey) {
        OnboardingTxResult tx = aiTransaction.execute(status -> submitOnboardingInTx(principal, request, idempotencyKey));
        if (!tx.replayed()) {
            if (tx.newSubjectRef() != null) {
                triggerAutoAiTaskQuietly(principal, tx.newSubjectRef());
            }
            if (tx.newQualificationRef() != null) {
                triggerAutoAiTaskQuietly(principal, tx.newQualificationRef());
            }
        }
        return new ServiceResult<>(tx.view(), tx.replayed());
    }

    private OnboardingTxResult submitOnboardingInTx(
            SecurityPrincipal principal, MerchantOnboardingSubmitRequestDTO request, String idempotencyKey) {
        requireRole(principal, RoleCodes.FOOD_MERCHANT);
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:onboarding:" + principal.accountId(), idempotencyKey, request);
        MerchantEntity existing = queryMapper.selectMerchantByAccountForUpdate(principal.accountId());
        if (decision.replayed()) {
            if (existing == null) {
                throw ApiExceptions.concurrencyConflict();
            }
            CertificationFacts facts = readCertificationFacts(existing);
            MerchantCertificationViews.CertificationStatusVO status = buildCertificationStatusVO(facts);
            boolean duplicated = "IDENTITY_OWNERSHIP_DISPUTED".equals(existing.getRegistrationStatusCode())
                    && "DUPLICATE_IDENTITY_DETECTED".equals(existing.getDisputeReasonCode());
            return new OnboardingTxResult(new MerchantCertificationViews.MerchantOnboardingSubmitVO(
                    existing.getMerchantRef(), existing.getMerchantTypeCode(), existing.getRegistrationStatusCode(),
                    existing.getVersion(), duplicated,
                    buildOnboardingGuidance(existing.getRegistrationStatusCode(), duplicated),
                    status.subject(), status.qualification()), true, null, null);
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        boolean submitSubject = request.getSubjectMaterials() != null && !request.getSubjectMaterials().isEmpty();
        boolean submitQualification = request.getQualificationMaterials() != null && !request.getQualificationMaterials().isEmpty();
        if (existing == null) {
            if (request.getMerchantTypeCode() == null || request.getMerchantTypeCode().isBlank()
                    || request.getIdentitySummary() == null || request.getIdentitySummary().isBlank()
                    || request.getIdentityValue() == null || request.getIdentityValue().isBlank()
                    || request.getAgencyProofRequired() == null
                    || !submitSubject || !submitQualification) {
                throw ApiExceptions.validation("首次一站式入驻须同时填写商户基础信息并提交主体与经营资质材料。");
            }
            CertificationMaterialPlan subjectPlan = validateMaterials(
                    request.getMerchantTypeCode(), true, request.getAgencyProofRequired(), request.getSubjectMaterials());
            CertificationMaterialPlan qualificationPlan = validateMaterials(
                    request.getMerchantTypeCode(), false, null, request.getQualificationMaterials());
            String fingerprint = Sha256.hex(request.getIdentityValue().trim());
            boolean duplicate = queryMapper.existsOtherMerchantByIdentityFingerprint(fingerprint, null);
            MerchantEntity merchant = new MerchantEntity();
            merchant.setMerchantRef(refGenerator.generate("mer"));
            merchant.setAccountId(principal.accountId());
            merchant.setMerchantTypeCode(request.getMerchantTypeCode());
            merchant.setRegistrationIdentitySummary(request.getIdentitySummary().trim());
            merchant.setRegistrationIdentityFingerprint(fingerprint);
            merchant.setRegistrationStatusCode(duplicate ? "IDENTITY_OWNERSHIP_DISPUTED" : "IN_PROGRESS");
            merchant.setDisputeReasonCode(duplicate ? "DUPLICATE_IDENTITY_DETECTED" : null);
            merchant.setCreatedAt(now);
            merchant.setUpdatedAt(now);
            merchant.setVersion(0L);
            if (merchantMapper.insert(merchant) != 1) {
                throw ApiExceptions.dependencyUnavailable();
            }
            appendRegistrationAudit(merchant, null, "IN_PROGRESS", "UNIFIED_ONBOARDING_SUBMITTED",
                    principal.accountId(), decision);
            if (duplicate) {
                appendRegistrationAudit(merchant, "IN_PROGRESS", "IDENTITY_OWNERSHIP_DISPUTED",
                        "DUPLICATE_IDENTITY_DETECTED", principal.accountId(), decision);
                Long adminId = createPlatformAdminTodo("MERCHANT_REGISTRATION_GOVERNANCE",
                        "疑似重复主体入驻待核实",
                        "商户一站式入驻检测到与已有活跃商户相同的证照识别指纹，请平台管理员核实主体归属争议。",
                        null, merchant.getMerchantRef(), merchant.getVersion());
                notifyAfterCommit(adminId,
                        "MERCHANT_REGISTRATION_DISPUTE:" + merchant.getMerchantRef() + ":v" + merchant.getVersion(),
                        "疑似重复主体入驻待核实", "新提交商户与已有主体识别指纹一致，请及时介入核查归属。",
                        merchant.getMerchantRef());
            }
            MerchantCertificationEntity subject = new MerchantCertificationEntity("SUBJECT");
            subject.setCertificationRef(refGenerator.generate("scert"));
            subject.setMerchantId(merchant.getId());
            subject.setCertificationVersion(1L);
            subject.setCurrentMarker(true);
            subject.setCurrentEffectStatusCode("NOT_SUBMITTED");
            subject.setProcessKindCode("FIRST");
            subject.setOriginProcessKindCode("FIRST");
            subject.setProcessStatusCode("IN_REVIEW");
            subject.setCreatedAt(now);
            subject.setUpdatedAt(now);
            subject.setVersion(0L);
            CertificationSubmissionRequestDTO subjectReq = wrapSubmission("FIRST", request.getAgencyProofRequired(),
                    request.getSubjectMaterials(), request.getCorrectionNote());
            insertSubjectSubmission(subject, null, subjectPlan, subjectReq, principal, null);

            MerchantCertificationEntity qualification = new MerchantCertificationEntity("QUALIFICATION");
            qualification.setCertificationRef(refGenerator.generate("qcert"));
            qualification.setMerchantId(merchant.getId());
            qualification.setCertificationVersion(1L);
            qualification.setCurrentMarker(true);
            qualification.setCurrentEffectStatusCode("NOT_SUBMITTED");
            qualification.setProcessKindCode("FIRST");
            qualification.setOriginProcessKindCode("FIRST");
            qualification.setProcessStatusCode("IN_REVIEW");
            qualification.setSubjectApplicabilityGateCode("CLEAR");
            qualification.setCreatedAt(now);
            qualification.setUpdatedAt(now);
            qualification.setVersion(0L);
            CertificationSubmissionRequestDTO qualificationReq = wrapSubmission("FIRST", null,
                    request.getQualificationMaterials(), request.getCorrectionNote());
            insertQualificationSubmission(qualification, null, qualificationPlan, qualificationReq, principal, null);

            audit(principal, RoleCodes.FOOD_MERCHANT, "MERCHANT_UNIFIED_ONBOARDING_SUBMITTED", "MERCHANT",
                    merchant.getMerchantRef(), "SUCCESS",
                    duplicate ? "DUPLICATE_IDENTITY_DISPUTED" : "UNIFIED_ONBOARDING_SUBMITTED",
                    decision, merchant.getMerchantRef());
            notifyAfterCommit(principal.accountId(),
                    "MERCHANT_ONBOARDING_SUBMITTED:" + merchant.getMerchantRef(),
                    duplicate ? "入驻资料已提交（主体归属核验中）" : "入驻资料已一次提交，等待平台审核",
                    buildOnboardingGuidance(merchant.getRegistrationStatusCode(), duplicate),
                    merchant.getMerchantRef());
            CertificationFacts facts = readCertificationFacts(merchant);
            MerchantCertificationViews.CertificationStatusVO status = buildCertificationStatusVO(facts);
            return new OnboardingTxResult(new MerchantCertificationViews.MerchantOnboardingSubmitVO(
                    merchant.getMerchantRef(), merchant.getMerchantTypeCode(), merchant.getRegistrationStatusCode(),
                    merchant.getVersion(), duplicate,
                    buildOnboardingGuidance(merchant.getRegistrationStatusCode(), duplicate),
                    status.subject(), status.qualification()), false,
                    subject.getCertificationRef(), qualification.getCertificationRef());
        }

        if (!Set.of("IN_PROGRESS", "CORRECTION_REQUIRED", "REGISTRATION_COMPLETED")
                .contains(existing.getRegistrationStatusCode())) {
            throw ApiExceptions.businessPrecondition("REGISTRATION_NOT_COMPLETED");
        }
        if (!submitSubject && !submitQualification) {
            throw ApiExceptions.validation("请至少提交主体认证或经营资质认证材料。");
        }
        if (request.getIdentitySummary() != null && !request.getIdentitySummary().isBlank()
                && !request.getIdentitySummary().trim().equals(existing.getRegistrationIdentitySummary())) {
            Long oldVer = existing.getVersion();
            existing.setRegistrationIdentitySummary(request.getIdentitySummary().trim());
            existing.setUpdatedAt(now);
            existing.setVersion(oldVer + 1);
            if (queryMapper.updateMerchant(existing, oldVer) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
        }
        String newSubjectRef = null;
        String newQualificationRef = null;
        if (submitSubject) {
            MerchantCertificationEntity currentSubject = queryMapper.selectCurrentSubjectForUpdate(existing.getId());
            if (currentSubject != null && "IN_REVIEW".equals(currentSubject.getProcessStatusCode())) {
                throw ApiExceptions.businessPrecondition("CERTIFICATION_CASE_ALREADY_IN_REVIEW");
            }
            if (request.getAgencyProofRequired() == null) {
                throw ApiExceptions.validation("提交主体认证须明确是否需要经办授权证明。");
            }
            CertificationMaterialPlan subjectPlan = validateMaterials(
                    existing.getMerchantTypeCode(), true, request.getAgencyProofRequired(), request.getSubjectMaterials());
            String requestedKind = resolveNextProcessKind(currentSubject);
            String originKind = resolveOriginProcessKind(requestedKind, currentSubject);
            long nextCertVer = currentSubject == null ? 1L : currentSubject.getCertificationVersion() + 1;
            String oldEffect = currentSubject == null ? null : currentSubject.getCurrentEffectStatusCode();
            if (currentSubject != null) {
                closeSubjectCurrent(currentSubject);
            }
            String nextEffect = oldEffect == null || "FIRST".equals(requestedKind) ? "NOT_SUBMITTED"
                    : "NORMAL_UPDATE".equals(requestedKind) ? "APPROVED_VALID" : oldEffect;
            MerchantCertificationEntity subject = new MerchantCertificationEntity("SUBJECT");
            subject.setCertificationRef(refGenerator.generate("scert"));
            subject.setMerchantId(existing.getId());
            subject.setCertificationVersion(nextCertVer);
            subject.setCurrentMarker(true);
            subject.setCurrentEffectStatusCode(nextEffect);
            subject.setProcessKindCode(requestedKind);
            subject.setOriginProcessKindCode(originKind);
            subject.setProcessStatusCode("IN_REVIEW");
            if ("APPROVED_VALID".equals(nextEffect) && currentSubject != null) {
                subject.setEffectiveAt(currentSubject.getEffectiveAt());
                subject.setExpiresAt(currentSubject.getExpiresAt());
            }
            subject.setCreatedAt(now);
            subject.setUpdatedAt(now);
            subject.setVersion(0L);
            CertificationSubmissionRequestDTO subjectReq = wrapSubmission(requestedKind, request.getAgencyProofRequired(),
                    request.getSubjectMaterials(), request.getCorrectionNote());
            insertSubjectSubmission(subject, currentSubject, subjectPlan, subjectReq, principal, null);
            newSubjectRef = subject.getCertificationRef();
        }
        if (submitQualification) {
            MerchantCertificationEntity currentQual = queryMapper.selectCurrentQualificationForUpdate(existing.getId());
            if (currentQual != null && "IN_REVIEW".equals(currentQual.getProcessStatusCode())) {
                throw ApiExceptions.businessPrecondition("CERTIFICATION_CASE_ALREADY_IN_REVIEW");
            }
            if (currentQual != null && !"CLEAR".equals(currentQual.getSubjectApplicabilityGateCode())) {
                throw ApiExceptions.businessPrecondition("SUBJECT_CERT_NOT_EFFECTIVE");
            }
            CertificationMaterialPlan qualPlan = validateMaterials(
                    existing.getMerchantTypeCode(), false, null, request.getQualificationMaterials());
            String requestedKind = resolveNextProcessKind(currentQual);
            String originKind = resolveOriginProcessKind(requestedKind, currentQual);
            long nextCertVer = currentQual == null ? 1L : currentQual.getCertificationVersion() + 1;
            String oldEffect = currentQual == null ? null : currentQual.getCurrentEffectStatusCode();
            if (currentQual != null) {
                closeQualificationCurrent(currentQual);
            }
            String nextEffect = oldEffect == null || "FIRST".equals(requestedKind) ? "NOT_SUBMITTED"
                    : "NORMAL_UPDATE".equals(requestedKind) ? "APPROVED_VALID" : oldEffect;
            MerchantCertificationEntity qualification = new MerchantCertificationEntity("QUALIFICATION");
            qualification.setCertificationRef(refGenerator.generate("qcert"));
            qualification.setMerchantId(existing.getId());
            qualification.setCertificationVersion(nextCertVer);
            qualification.setCurrentMarker(true);
            qualification.setCurrentEffectStatusCode(nextEffect);
            qualification.setProcessKindCode(requestedKind);
            qualification.setOriginProcessKindCode(originKind);
            qualification.setProcessStatusCode("IN_REVIEW");
            qualification.setSubjectApplicabilityGateCode("CLEAR");
            if ("APPROVED_VALID".equals(nextEffect) && currentQual != null) {
                qualification.setEffectiveAt(currentQual.getEffectiveAt());
                qualification.setExpiresAt(currentQual.getExpiresAt());
            }
            qualification.setCreatedAt(now);
            qualification.setUpdatedAt(now);
            qualification.setVersion(0L);
            CertificationSubmissionRequestDTO qualReq = wrapSubmission(requestedKind, null,
                    request.getQualificationMaterials(), request.getCorrectionNote());
            insertQualificationSubmission(qualification, currentQual, qualPlan, qualReq, principal, null);
            newQualificationRef = qualification.getCertificationRef();
        }
        audit(principal, RoleCodes.FOOD_MERCHANT, "MERCHANT_ONBOARDING_STAGE_SUBMITTED", "MERCHANT",
                existing.getMerchantRef(), "SUCCESS", "ONBOARDING_STAGE_SUBMITTED",
                decision, existing.getMerchantRef());
        CertificationFacts facts = readCertificationFacts(existing);
        MerchantCertificationViews.CertificationStatusVO status = buildCertificationStatusVO(facts);
        return new OnboardingTxResult(new MerchantCertificationViews.MerchantOnboardingSubmitVO(
                existing.getMerchantRef(), existing.getMerchantTypeCode(), existing.getRegistrationStatusCode(),
                existing.getVersion(), false,
                "已补充/补正提交认证材料，平台审核员将尽快复核。",
                status.subject(), status.qualification()), false, newSubjectRef, newQualificationRef);
    }

    @Override
    @Transactional(readOnly = true)
    public MerchantCertificationViews.ReviewWorkbenchVO getReviewWorkbench(
            SecurityPrincipal principal, String merchantRef) {
        ScopeGuard.RoleContext role = requireAnyRole(principal,
                Set.of(RoleCodes.PLATFORM_CERT_REVIEWER, RoleCodes.PLATFORM_ADMIN));
        MerchantEntity merchant = queryMapper.selectMerchantByRef(merchantRef);
        if (merchant == null) {
            throw ApiExceptions.notFound();
        }
        CertificationFacts facts = readCertificationFacts(merchant);
        MerchantCertificationViews.CertificationStatusVO status = buildCertificationStatusVO(facts);
        List<AiProcessingTaskEntity> rawTasks = new ArrayList<>();
        List<String> resourceRefs = new ArrayList<>();
        if (facts.subject() != null) {
            resourceRefs.add(facts.subject().getCertificationRef());
            rawTasks.addAll(aiTaskMapper.selectList(new QueryWrapper<AiProcessingTaskEntity>()
                    .eq("certification_id", facts.subject().getId())
                    .orderByDesc("created_at", "ai_processing_task_id")));
        }
        if (facts.qualification() != null) {
            resourceRefs.add(facts.qualification().getCertificationRef());
            rawTasks.addAll(aiTaskMapper.selectList(new QueryWrapper<AiProcessingTaskEntity>()
                    .eq("certification_id", facts.qualification().getId())
                    .orderByDesc("created_at", "ai_processing_task_id")));
        }
        List<MerchantCertificationViews.AiTaskVO> aiTasks = rawTasks.stream().map(this::toAiTask).toList();
        for (MerchantCertificationViews.AiTaskVO task : aiTasks) {
            resourceRefs.add(task.getTaskRef());
        }
        boolean dutyActive = false;
        if (RoleCodes.PLATFORM_CERT_REVIEWER.equals(role.roleCode())) {
            if (facts.subject() != null && queryMapper.existsActiveReviewerDuty(principal.accountId(), facts.subject().getCertificationRef())) {
                dutyActive = true;
            } else if (facts.qualification() != null && queryMapper.existsActiveReviewerDuty(principal.accountId(), facts.qualification().getCertificationRef())) {
                dutyActive = true;
            }
        }
        ActiveReviewerRecord assigned = resourceRefs.isEmpty() ? null : queryMapper.selectAssignedReviewerForRefs(resourceRefs);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<MerchantCertificationViews.ReviewerOptionVO> reviewers = queryMapper.listActiveReviewers(now).stream()
                .map(r -> new MerchantCertificationViews.ReviewerOptionVO(r.getAccountRef(), r.getLoginIdentifier()))
                .toList();
        boolean duplicateSuspected = queryMapper.existsOtherMerchantByIdentityFingerprint(
                merchant.getRegistrationIdentityFingerprint(), merchant.getId());
        List<MerchantCertificationViews.FieldComparisonVO> comparisons = buildFieldComparisons(
                merchant, status.subject(), status.qualification(), aiTasks);
        return new MerchantCertificationViews.ReviewWorkbenchVO(
                merchant.getMerchantRef(),
                merchant.getMerchantTypeCode(),
                merchant.getRegistrationIdentitySummary(),
                merchant.getRegistrationStatusCode(),
                merchant.getVersion(),
                merchant.getDisputeReasonCode(),
                duplicateSuspected,
                merchant.getCreatedAt(),
                merchant.getUpdatedAt(),
                status.subject(),
                status.qualification(),
                status.subjectUsable(),
                status.qualificationUsable(),
                dutyActive,
                assigned == null ? null : assigned.getAccountRef(),
                assigned == null ? null : assigned.getLoginIdentifier(),
                reviewers,
                aiTasks,
                comparisons,
                COMMON_REJECTION_REASONS);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.CertificationStatusVO> decideWorkbench(
            SecurityPrincipal principal, String merchantRef,
            WorkbenchReviewDecisionRequestDTO request, String idempotencyKey) {
        requireRole(principal, RoleCodes.PLATFORM_CERT_REVIEWER);
        if (request == null || (request.getSubjectDecision() == null && request.getQualificationDecision() == null)) {
            throw ApiExceptions.validation("请至少提交主体认证或经营资质认证的审核结论。");
        }
        MerchantEntity merchant = queryMapper.selectMerchantByRefForUpdate(merchantRef);
        if (merchant == null) {
            throw ApiExceptions.notFound();
        }
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:workbench:decision:" + merchantRef + ":" + principal.accountId(), idempotencyKey, request);
        if (decision.replayed()) {
            return new ServiceResult<>(buildCertificationStatusVO(readCertificationFacts(merchant)), true);
        }
        boolean anyApprove = (request.getSubjectDecision() != null
                && "APPROVED".equals(request.getSubjectDecision().getConclusionCode()))
                || (request.getQualificationDecision() != null
                && "APPROVED".equals(request.getQualificationDecision().getConclusionCode()));
        if (anyApprove && Set.of("IDENTITY_OWNERSHIP_DISPUTED", "MERCHANT_TYPE_REVIEW_REQUIRED", "NOT_ESTABLISHED")
                .contains(merchant.getRegistrationStatusCode())) {
            throw ApiExceptions.businessPrecondition("REGISTRATION_NOT_COMPLETED");
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        MerchantCertificationEntity currentSubject = queryMapper.selectCurrentSubjectForUpdate(merchant.getId());
        MerchantCertificationEntity currentQual = queryMapper.selectCurrentQualificationForUpdate(merchant.getId());
        if (request.getSubjectDecision() != null) {
            if (currentSubject == null) {
                throw ApiExceptions.notFound();
            }
            CertificationTarget subjectTarget = CertificationTarget.subject(merchant, currentSubject);
            requireReviewable(subjectTarget);
            requireReviewerDuty(principal, currentSubject.getCertificationRef());
            if ("APPROVED".equals(request.getSubjectDecision().getConclusionCode())
                    && Set.of("IN_PROGRESS", "CORRECTION_REQUIRED").contains(merchant.getRegistrationStatusCode())) {
                if (queryMapper.existsOtherMerchantByIdentityFingerprint(
                        merchant.getRegistrationIdentityFingerprint(), merchant.getId())) {
                    throw ApiExceptions.businessPrecondition("REGISTRATION_NOT_COMPLETED");
                }
                String previousStatus = merchant.getRegistrationStatusCode();
                Long expectedMerchantVersion = merchant.getVersion();
                merchant.setRegistrationStatusCode("REGISTRATION_COMPLETED");
                merchant.setRegistrationCompletedAt(now);
                merchant.setDisputeReasonCode(null);
                merchant.setUpdatedAt(now);
                merchant.setVersion(expectedMerchantVersion + 1);
                if (queryMapper.updateMerchant(merchant, expectedMerchantVersion) != 1) {
                    throw ApiExceptions.concurrencyConflict();
                }
                appendRegistrationAudit(merchant, previousStatus, "REGISTRATION_COMPLETED",
                        "UNIFIED_ONBOARDING_REGISTRATION_CONFIRMED", principal.accountId(), decision,
                        trim("无争议入驻注册在联合主体审核时一并确认：" + request.getSubjectDecision().getReasonSummary(), 500));
                audit(principal, RoleCodes.PLATFORM_CERT_REVIEWER, "MERCHANT_REGISTRATION_CONFIRMED_IN_REVIEW",
                        "MERCHANT", merchantRef, "SUCCESS", "UNIFIED_ONBOARDING_REGISTRATION_CONFIRMED",
                        null, merchantRef);
            }
            CertificationReviewRequestDTO subReviewReq = toStageReviewRequest(request.getSubjectDecision(), false);
            applyStageReviewDecision(principal, subjectTarget, currentSubject.getCertificationRef(),
                    subReviewReq, null, now);
        }
        if (request.getQualificationDecision() != null) {
            if (currentQual == null) {
                throw ApiExceptions.notFound();
            }
            CertificationTarget qualTarget = CertificationTarget.qualification(merchant, currentQual);
            requireReviewable(qualTarget);
            requireReviewerDuty(principal, currentQual.getCertificationRef());
            CertificationReviewRequestDTO qualReviewReq = toStageReviewRequest(request.getQualificationDecision(), true);
            applyStageReviewDecision(principal, qualTarget, currentQual.getCertificationRef(),
                    qualReviewReq, null, now);
        }
        audit(principal, RoleCodes.PLATFORM_CERT_REVIEWER, "MERCHANT_WORKBENCH_DECISION_COMPLETED",
                "MERCHANT", merchantRef, "SUCCESS", "WORKBENCH_DECIDED", decision, merchantRef);
        return new ServiceResult<>(buildCertificationStatusVO(readCertificationFacts(merchant)), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.WorkbenchAssignResultVO> assignWorkbench(
            SecurityPrincipal principal, String merchantRef,
            WorkbenchAssignRequestDTO request, String idempotencyKey) {
        ScopeGuard.RoleContext role = requireAnyRole(principal,
                Set.of(RoleCodes.PLATFORM_CERT_REVIEWER, RoleCodes.PLATFORM_ADMIN));
        MerchantEntity merchant = queryMapper.selectMerchantByRefForUpdate(merchantRef);
        if (merchant == null) {
            throw ApiExceptions.notFound();
        }
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:workbench:assign:" + merchantRef + ":" + principal.accountId(), idempotencyKey, request);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Long targetAccountId;
        String targetRef = request == null ? null : request.getTargetReviewerAccountRef();
        if (targetRef == null || targetRef.isBlank()) {
            if (!RoleCodes.PLATFORM_CERT_REVIEWER.equals(role.roleCode())) {
                throw ApiExceptions.validation("平台管理员转派审单任务须指定目标审核员账号引用。");
            }
            targetAccountId = principal.accountId();
        } else {
            targetAccountId = queryMapper.selectActiveReviewerAccountIdByRef(targetRef, now);
            if (targetAccountId == null) {
                throw ApiExceptions.businessPrecondition("REVIEWER_NOT_AUTHORIZED");
            }
        }
        ActiveReviewerRecord targetReviewer = queryMapper.selectActiveReviewerByAccountId(targetAccountId, now);
        if (targetReviewer == null) {
            throw ApiExceptions.businessPrecondition("REVIEWER_NOT_AUTHORIZED");
        }
        if (decision.replayed()) {
            return new ServiceResult<>(new MerchantCertificationViews.WorkbenchAssignResultVO(
                    merchantRef, targetReviewer.getAccountRef(), targetReviewer.getLoginIdentifier(), 0, 0), true);
        }
        TodoItemMapper todoItemMapper = todoItemMapperProvider == null ? null : todoItemMapperProvider.getIfAvailable();
        if (todoItemMapper == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        MerchantCertificationEntity subject = queryMapper.selectCurrentSubjectForUpdate(merchant.getId());
        MerchantCertificationEntity qual = queryMapper.selectCurrentQualificationForUpdate(merchant.getId());
        List<String> resourceRefs = new ArrayList<>();
        if (subject != null) {
            resourceRefs.add(subject.getCertificationRef());
            for (AiProcessingTaskEntity task : aiTaskMapper.selectList(new QueryWrapper<AiProcessingTaskEntity>()
                    .eq("certification_id", subject.getId()))) {
                resourceRefs.add(task.getTaskRef());
            }
        }
        if (qual != null) {
            resourceRefs.add(qual.getCertificationRef());
            for (AiProcessingTaskEntity task : aiTaskMapper.selectList(new QueryWrapper<AiProcessingTaskEntity>()
                    .eq("certification_id", qual.getId()))) {
                resourceRefs.add(task.getTaskRef());
            }
        }
        if (resourceRefs.isEmpty()) {
            return new ServiceResult<>(new MerchantCertificationViews.WorkbenchAssignResultVO(
                    merchantRef, targetReviewer.getAccountRef(), targetReviewer.getLoginIdentifier(), 0, 0), false);
        }
        List<TodoItem> pendingTodos = todoItemMapper.selectPendingMerchantTodosByRefsForUpdate(resourceRefs);
        int transferred = 0;
        int created = 0;
        Set<String> coveredRefs = new HashSet<>();
        String reasonText = request != null && request.getReasonSummary() != null && !request.getReasonSummary().isBlank()
                ? request.getReasonSummary().trim()
                : (targetAccountId.equals(principal.accountId()) ? "审单台认领任务" : "审单台转派任务");
        for (TodoItem old : pendingTodos) {
            String trailingRef = extractTrailingRef(old.getSourceEventKey(), old.getTodoRef());
            coveredRefs.add(trailingRef);
            if (targetAccountId.equals(old.getAssigneeAccountId())) {
                continue;
            }
            if (todoItemMapper.markTransferred(old.getId(), old.getVersion(), now) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            String assignKey = "MERCHANT_CERTIFICATION:ASSIGN:" + old.getTodoRef() + ":" + trailingRef;
            String newTodoRef = todoService.createRequired(new TodoService.TodoCommand(
                    targetAccountId, old.getOrganizerId(), old.getMarketId(), assignKey,
                    old.getTodoTypeCode(), old.getTitle(), old.getSummary(), old.getDueAt()));
            requiredAuditService.record(new AuditEvent(
                    refGenerator.generate("evt"), "HUMAN", principal.accountId(), role.roleCode(),
                    null, null, "MERCHANT_REVIEW_TODO_ASSIGNED", "TODO", old.getTodoRef(),
                    "SUCCESS", "WORKBENCH_ASSIGN",
                    trim(reasonText + " [from:" + old.getAssigneeAccountId() + "->to:" + targetAccountId + "]", 500),
                    null, null, null,
                    "TODO", newTodoRef, now));
            transferred++;
            created++;
        }
        if (subject != null && "IN_REVIEW".equals(subject.getProcessStatusCode())
                && !coveredRefs.contains(subject.getCertificationRef())) {
            String newTodoRef = todoService.createRequired(new TodoService.TodoCommand(
                    targetAccountId, null, null,
                    "MERCHANT_CERTIFICATION:ASSIGN:CLAIM:" + subject.getCertificationRef(),
                    "SUBJECT_CERTIFICATION_REVIEW", "主体认证待审核", "审单台认领主体认证审核任务。", null));
            requiredAuditService.record(new AuditEvent(
                    refGenerator.generate("evt"), "HUMAN", principal.accountId(), role.roleCode(),
                    null, null, "MERCHANT_REVIEW_TODO_ASSIGNED", "CERTIFICATION", subject.getCertificationRef(),
                    "SUCCESS", "WORKBENCH_CLAIM", trim(reasonText, 500),
                    null, null, null,
                    "TODO", newTodoRef, now));
            created++;
        }
        if (qual != null && ("IN_REVIEW".equals(qual.getProcessStatusCode())
                || "SUBJECT_RECHECK_REQUIRED".equals(qual.getSubjectApplicabilityGateCode()))
                && !coveredRefs.contains(qual.getCertificationRef())) {
            String newTodoRef = todoService.createRequired(new TodoService.TodoCommand(
                    targetAccountId, null, null,
                    "MERCHANT_CERTIFICATION:ASSIGN:CLAIM:" + qual.getCertificationRef(),
                    "QUALIFICATION_CERTIFICATION_REVIEW", "资质认证待审核", "审单台认领经营资质审核任务。", null));
            requiredAuditService.record(new AuditEvent(
                    refGenerator.generate("evt"), "HUMAN", principal.accountId(), role.roleCode(),
                    null, null, "MERCHANT_REVIEW_TODO_ASSIGNED", "CERTIFICATION", qual.getCertificationRef(),
                    "SUCCESS", "WORKBENCH_CLAIM", trim(reasonText, 500),
                    null, null, null,
                    "TODO", newTodoRef, now));
            created++;
        }
        audit(principal, role.roleCode(), "MERCHANT_WORKBENCH_ASSIGNED", "MERCHANT", merchantRef,
                "SUCCESS", "WORKBENCH_ASSIGN", decision, merchantRef);
        return new ServiceResult<>(new MerchantCertificationViews.WorkbenchAssignResultVO(
                merchantRef, targetReviewer.getAccountRef(), targetReviewer.getLoginIdentifier(), transferred, created), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> reportWorkbenchDispute(
            SecurityPrincipal principal, String merchantRef,
            WorkbenchReportDisputeRequestDTO request, String idempotencyKey) {
        requireRole(principal, RoleCodes.PLATFORM_CERT_REVIEWER);
        MerchantEntity merchant = queryMapper.selectMerchantByRefForUpdate(merchantRef);
        if (merchant == null) {
            throw ApiExceptions.notFound();
        }
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:workbench:dispute:" + merchantRef + ":" + principal.accountId(), idempotencyKey, request);
        if (decision.replayed()) {
            return new ServiceResult<>(toRegistration(merchant), true);
        }
        if (!request.getExpectedVersion().equals(merchant.getVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        String targetStatus = "MERCHANT_TYPE_MISMATCH".equals(request.getDisputeKind())
                ? "MERCHANT_TYPE_REVIEW_REQUIRED" : "IDENTITY_OWNERSHIP_DISPUTED";
        String reasonCode = "DUPLICATE_IDENTITY".equals(request.getDisputeKind())
                ? "DUPLICATE_IDENTITY_DETECTED"
                : "MERCHANT_TYPE_MISMATCH".equals(request.getDisputeKind())
                        ? "MERCHANT_TYPE_REVIEW_REQUIRED" : "OWNERSHIP_DISPUTED";
        if (targetStatus.equals(merchant.getRegistrationStatusCode())) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        String previous = merchant.getRegistrationStatusCode();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        merchant.setRegistrationStatusCode(targetStatus);
        merchant.setRegistrationCompletedAt(null);
        merchant.setDisputeReasonCode("IDENTITY_OWNERSHIP_DISPUTED".equals(targetStatus) ? reasonCode : null);
        merchant.setUpdatedAt(now);
        merchant.setVersion(merchant.getVersion() + 1);
        if (queryMapper.updateMerchant(merchant, request.getExpectedVersion()) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        appendRegistrationAudit(merchant, previous, targetStatus, reasonCode, principal.accountId(),
                decision, trim(request.getReasonSummary(), 500));
        Long adminId = createPlatformAdminTodo("MERCHANT_REGISTRATION_GOVERNANCE",
                "审核员上报商户主体/类型争议待治理",
                request.getReasonSummary().trim(), null, merchantRef, merchant.getVersion());
        notifyAfterCommit(adminId,
                "MERCHANT_REGISTRATION_DISPUTE:" + merchantRef + ":v" + merchant.getVersion(),
                "审核员上报商户注册争议", request.getReasonSummary().trim(), merchantRef);
        audit(principal, RoleCodes.PLATFORM_CERT_REVIEWER, "MERCHANT_REGISTRATION_DISPUTE_REPORTED",
                "MERCHANT", merchantRef, "SUCCESS", reasonCode, decision, merchantRef);
        return new ServiceResult<>(toRegistration(merchant), false);
    }

    private CertificationFacts readCertificationFacts(SecurityPrincipal principal, String merchantRef) {
        ScopeGuard.RoleContext role = requireAnyRole(principal,
                Set.of(RoleCodes.FOOD_MERCHANT, RoleCodes.PLATFORM_CERT_REVIEWER, RoleCodes.PLATFORM_ADMIN));
        MerchantEntity merchant = queryMapper.selectMerchantByRef(merchantRef);
        if (merchant == null || (RoleCodes.FOOD_MERCHANT.equals(role.roleCode())
                && !merchant.getAccountId().equals(principal.accountId()))) {
            throw ApiExceptions.notFound();
        }
        return readCertificationFacts(merchant);
    }

    private CertificationFacts readCertificationFacts(MerchantEntity merchant) {
        MerchantCertificationEntity subject = queryMapper.selectCurrentSubject(merchant.getId());
        MerchantCertificationEntity qualification = queryMapper.selectCurrentQualification(merchant.getId());
        MerchantCertificationEntity subjectBasis = certificationMapper.selectOne(Wrappers.<MerchantCertificationEntity>lambdaQuery()
                .eq(MerchantCertificationEntity::getCertKindCode, "SUBJECT")
                .eq(MerchantCertificationEntity::getMerchantId, merchant.getId())
                .eq(MerchantCertificationEntity::getDecisionCode, "APPROVED")
                .eq(MerchantCertificationEntity::getCurrentEffectStatusCode, "APPROVED_VALID")
                .orderByDesc(MerchantCertificationEntity::getCertificationVersion).last("LIMIT 1"));
        MerchantCertificationEntity qualificationBasis = certificationMapper.selectOne(Wrappers.<MerchantCertificationEntity>lambdaQuery()
                .eq(MerchantCertificationEntity::getCertKindCode, "QUALIFICATION")
                .eq(MerchantCertificationEntity::getMerchantId, merchant.getId())
                .eq(MerchantCertificationEntity::getDecisionCode, "APPROVED")
                .eq(MerchantCertificationEntity::getCurrentEffectStatusCode, "APPROVED_VALID")
                .orderByDesc(MerchantCertificationEntity::getCertificationVersion).last("LIMIT 1"));
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        boolean subjectUsable = "REGISTRATION_COMPLETED".equals(merchant.getRegistrationStatusCode())
                && subject != null && "APPROVED_VALID".equals(subject.getCurrentEffectStatusCode())
                && subjectBasis != null && validPeriod(subjectBasis.getEffectiveAt(), subjectBasis.getExpiresAt(), now);
        boolean qualificationUsable = subjectUsable && qualification != null
                && "APPROVED_VALID".equals(qualification.getCurrentEffectStatusCode())
                && "CLEAR".equals(qualification.getSubjectApplicabilityGateCode()) && qualificationBasis != null
                && validPeriod(qualificationBasis.getEffectiveAt(), qualificationBasis.getExpiresAt(), now);
        return new CertificationFacts(merchant, subject, qualification, subjectBasis, qualificationBasis,
                subjectUsable, qualificationUsable);
    }

    private boolean validPeriod(LocalDateTime from, LocalDateTime until, LocalDateTime now) {
        return (from == null || !from.isAfter(now)) && (until == null || until.isAfter(now));
    }

    private List<String> applicableCodes(List<CertificationMaterialEntity> materials) {
        return materials.stream().filter(item -> !"NOT_APPLICABLE".equals(item.getApplicabilityCode()))
                .map(CertificationMaterialEntity::getMaterialCode).sorted().toList();
    }

    private record CertificationFacts(MerchantEntity merchant, MerchantCertificationEntity subject,
                                       MerchantCertificationEntity qualification, MerchantCertificationEntity subjectBasis,
                                       MerchantCertificationEntity qualificationBasis,
                                       boolean subjectUsable, boolean qualificationUsable) {
    }

    private void insertSubjectSubmission(MerchantCertificationEntity certification, MerchantCertificationEntity old,
                                         CertificationMaterialPlan plan, CertificationSubmissionRequestDTO request,
                                         SecurityPrincipal principal, IdempotencyGuard.Decision decision) {
        if (certificationMapper.insert(certification) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        appendSubjectTransitions(certification, old == null ? null : old.getCurrentEffectStatusCode(),
                certification.getCurrentEffectStatusCode(), old == null ? null : old.getProcessStatusCode(),
                certification.getProcessStatusCode(), principal.accountId(), LocalDateTime.now(ZoneOffset.UTC));
        insertMaterials(certification.getId(), null, certification.getCertificationVersion(), plan, request, principal);
        createReviewerTodo("SUBJECT_CERTIFICATION_REVIEW", "主体认证待审核", "请完成主体认证人工审核。", null,
                certification.getCertificationRef(), principal.accountId());
        audit(principal, RoleCodes.FOOD_MERCHANT, "SUBJECT_CERTIFICATION_SUBMITTED", "CERTIFICATION",
                certification.getCertificationRef(), "SUCCESS", certification.getProcessKindCode(), decision,
                certification.getCertificationRef());
    }

    private void insertQualificationSubmission(MerchantCertificationEntity certification, MerchantCertificationEntity old,
                                               CertificationMaterialPlan plan, CertificationSubmissionRequestDTO request,
                                               SecurityPrincipal principal, IdempotencyGuard.Decision decision) {
        if (certificationMapper.insert(certification) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        appendQualificationTransitions(certification, old == null ? null : old.getCurrentEffectStatusCode(),
                certification.getCurrentEffectStatusCode(), old == null ? null : old.getProcessStatusCode(),
                certification.getProcessStatusCode(), principal.accountId(), LocalDateTime.now(ZoneOffset.UTC));
        insertMaterials(null, certification.getId(), certification.getCertificationVersion(), plan, request, principal);
        createReviewerTodo("QUALIFICATION_CERTIFICATION_REVIEW", "资质认证待审核", "请完成经营资质人工审核。", null,
                certification.getCertificationRef(), principal.accountId());
        audit(principal, RoleCodes.FOOD_MERCHANT, "QUALIFICATION_CERTIFICATION_SUBMITTED", "CERTIFICATION",
                certification.getCertificationRef(), "SUCCESS", certification.getProcessKindCode(), decision,
                certification.getCertificationRef());
    }

    private void insertMaterials(Long subjectId, Long qualificationId, Long certificationVersion,
                                 CertificationMaterialPlan plan, CertificationSubmissionRequestDTO request,
                                 SecurityPrincipal principal) {
        for (CertificationMaterialRequestDTO item : request.getMaterials()) {
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
            CertificationMaterialEntity material = new CertificationMaterialEntity();
            material.setMaterialRef(refGenerator.generate("mat"));
            material.setCertificationId(subjectId != null ? subjectId : qualificationId);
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
            if (item.getFileRefs() != null && !item.getFileRefs().isEmpty()) {
                certificationFileService.bindExistingFiles(material.getId(), principal.accountId(), item.getFileRefs());
            }
            if (item.getStructuredFields() != null) {
                insertStructuredFields(material.getId(), item.getMaterialCode(), item.getStructuredFields(), principal.accountId(), now);
            }
        }
    }

    private void confirmStallSubjectIdentity(MerchantCertificationEntity subject, Long reviewer, LocalDateTime now) {
        List<CertificationMaterialEntity> materials = queryMapper.selectMaterialsBySubject(subject.getId());
        Set<String> codes = new HashSet<>(materials.stream().map(CertificationMaterialEntity::getMaterialCode).toList());
        if (!codes.containsAll(Set.of("MAT-VS-001", "MAT-VS-002", "MAT-VQ-001"))) {
            throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
        }
        List<Long> ids = materials.stream().map(CertificationMaterialEntity::getId).toList();
        structuredFieldMapper.update(null, Wrappers.<MaterialStructuredFieldEntity>lambdaUpdate()
                .in(MaterialStructuredFieldEntity::getMerchantMaterialId, ids)
                .in(MaterialStructuredFieldEntity::getFieldCode, "VS_IDENTITY_CHECK_RESULT", "VS_HOLDER_SUMMARY")
                .set(MaterialStructuredFieldEntity::getManuallyConfirmed, true)
                .set(MaterialStructuredFieldEntity::getCorrectedByAccountId, reviewer)
                .set(MaterialStructuredFieldEntity::getCorrectedAt, now)
                .set(MaterialStructuredFieldEntity::getUpdatedAt, now));
    }

    private void confirmQualificationMinimumSummary(MerchantCertificationEntity qualification,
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
            if (summaryFields.stream().noneMatch(field -> "FQ_EXEMPTION_REASON".equals(field.getFieldCode()))) {
                insertStructuredFields(summary.getId(), "MAT-FQ-004",
                        Map.of("FQ_EXEMPTION_REASON", request.getReasonSummary()), reviewerAccountId, now);
            }
            for (String materialCode : FIXED_QUALIFICATION_LICENSES) {
                CertificationMaterialEntity notApplicable = new CertificationMaterialEntity();
                notApplicable.setMaterialRef(refGenerator.generate("mat"));
                notApplicable.setCertificationId(qualification.getId());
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

    private void confirmFoodStallQualificationMaterials(MerchantCertificationEntity qualification,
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
            structuredFieldMapper.update(null, Wrappers.<MaterialStructuredFieldEntity>lambdaUpdate()
                    .eq(MaterialStructuredFieldEntity::getMerchantMaterialId, material.getId())
                    .set(MaterialStructuredFieldEntity::getManuallyConfirmed, true)
                    .set(MaterialStructuredFieldEntity::getCorrectedByAccountId, reviewerAccountId)
                    .set(MaterialStructuredFieldEntity::getCorrectedAt, now)
                    .set(MaterialStructuredFieldEntity::getUpdatedAt, now));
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
            field.setManuallyConfirmed(false);
            field.setCreatedAt(now);
            field.setUpdatedAt(now);
            if (structuredFieldMapper.insert(field) != 1) {
                throw ApiExceptions.dependencyUnavailable();
            }
        }
    }

    private CertificationMaterialPlan validateMaterials(String merchantType, boolean subject,
                                                         Boolean agencyProofRequired,
                                                         List<CertificationMaterialRequestDTO> materials) {
        if (subject && agencyProofRequired == null) {
            throw ApiExceptions.validation("主体认证须明确是否需要经办授权证明。");
        }
        Set<String> allowed = subject
                ? "FIXED_FOOD_MERCHANT".equals(merchantType) ? FIXED_SUBJECT
                        : Set.of("MAT-VS-001", "MAT-VS-002", "MAT-VS-003", "MAT-VQ-001")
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
            String summaryField = switch (code) {
                case "MAT-VS-001" -> "VS_IDENTITY_CHECK_RESULT";
                case "MAT-VS-002" -> "VS_HOLDER_SUMMARY";
                case "MAT-FQ-004" -> "FQ_MINIMUM_QUALIFICATION_SUMMARY";
                case "MAT-VQ-002" -> "VQ_LOCATION_TIME_JURISDICTION_SUMMARY";
                case "MAT-VQ-003" -> "VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY";
                default -> null;
            };
            if (summaryField != null && (material.getStructuredFields() == null
                    || material.getStructuredFields().get(summaryField) == null
                    || material.getStructuredFields().get(summaryField).isBlank())) {
                throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
            }
            if (summaryField == null && (material.getFileRefs() == null || material.getFileRefs().isEmpty())) {
                throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
            }
            if (!subject && "MAT-FQ-004".equals(code)) {
                qualificationSummary = material;
            }
        }
        if (subject) {
            Set<String> required = new HashSet<>();
            if ("FIXED_FOOD_MERCHANT".equals(merchantType)) {
                if (actual.contains("MAT-FS-001") == actual.contains("MAT-FS-003")) {
                    throw ApiExceptions.businessPrecondition("MATERIAL_INAPPLICABLE");
                }
                boolean enterprise = actual.contains("MAT-FS-001");
                required.add(enterprise ? "MAT-FS-001" : "MAT-FS-003");
                if (agencyProofRequired) {
                    required.add(enterprise ? "MAT-FS-002" : "MAT-FS-004");
                }
            } else {
                required.addAll(Set.of("MAT-VS-001", "MAT-VS-002", "MAT-VQ-001"));
                if (agencyProofRequired) {
                    required.add("MAT-VS-003");
                }
            }
            if (!actual.containsAll(required)) {
                throw ApiExceptions.businessPrecondition("MATERIAL_REQUIRED");
            }
            if (!required.equals(actual)) {
                throw ApiExceptions.businessPrecondition("MATERIAL_INAPPLICABLE");
            }
        } else if ("FOOD_STALL".equals(merchantType)) {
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
        Long currentVersion = current instanceof MerchantCertificationEntity subject
                ? subject.getVersion() : ((MerchantCertificationEntity) current).getVersion();
        if (expectedVersion == null || !expectedVersion.equals(currentVersion)) {
            throw ApiExceptions.concurrencyConflict();
        }
        String effect = current instanceof MerchantCertificationEntity subject
                ? subject.getCurrentEffectStatusCode() : ((MerchantCertificationEntity) current).getCurrentEffectStatusCode();
        String status = current instanceof MerchantCertificationEntity subject
                ? subject.getProcessStatusCode() : ((MerchantCertificationEntity) current).getProcessStatusCode();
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
        String origin = current instanceof MerchantCertificationEntity subject
                ? subject.getOriginProcessKindCode()
                : ((MerchantCertificationEntity) current).getOriginProcessKindCode();
        if (origin == null) {
            origin = current instanceof MerchantCertificationEntity subject
                    ? subject.getProcessKindCode()
                    : ((MerchantCertificationEntity) current).getProcessKindCode();
        }
        if (!Set.of("FIRST", "NORMAL_UPDATE", "REAUTHENTICATION").contains(origin)) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_CORRECTION_NOT_ALLOWED");
        }
        return origin;
    }

    private void preserveCorrectionOrigin(MerchantCertificationEntity item) {
        if (item.getOriginProcessKindCode() == null) {
            item.setOriginProcessKindCode(item.getProcessKindCode());
        }
    }

    private void requireReviewable(CertificationTarget target) {
        if ("CLOSED".equals(target.processStatus()) && !(target.qualification() != null
                && "SUBJECT_RECHECK_REQUIRED".equals(target.qualification().getSubjectApplicabilityGateCode()))) {
            throw ApiExceptions.businessPrecondition("CERTIFICATION_CASE_ALREADY_IN_REVIEW");
        }
    }

    private void closeSubjectCurrent(MerchantCertificationEntity current) {
        Long expected = current.getVersion();
        current.setCurrentMarker(false);
        current.setVersion(expected + 1);
        current.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
        if (queryMapper.updateSubject(current, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
    }

    private void closeQualificationCurrent(MerchantCertificationEntity current) {
        Long expected = current.getVersion();
        current.setCurrentMarker(false);
        current.setVersion(expected + 1);
        current.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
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
        review.setCertificationId(target.subject() != null ? target.subject().getId() : target.qualification().getId());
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

    private void appendSubjectTransitions(MerchantCertificationEntity item, String oldEffect, String newEffect,
                                          String oldProcess, String newProcess, Long actor, LocalDateTime now) {
        if (oldEffect == null || !oldEffect.equals(newEffect)) {
            MerchantCertificationStateTransitionEntity transition = new MerchantCertificationStateTransitionEntity();
            transition.setCertificationId(item.getId());
            transition.setStateDimensionCode("EFFECTIVENESS");
            transition.setFromStateCode(oldEffect);
            transition.setToStateCode(newEffect);
            transition.setReasonCode("CERTIFICATION_PROCESSING");
            transition.setActorAccountId(actor);
            transition.setRequestId(RequestIdContext.current());
            transition.setOccurredAt(now);
            certificationTransitionMapper.insert(transition);
        }
        if (oldProcess == null || !oldProcess.equals(newProcess)) {
            MerchantCertificationStateTransitionEntity transition = new MerchantCertificationStateTransitionEntity();
            transition.setCertificationId(item.getId());
            transition.setStateDimensionCode("PROCESSING_PROGRESS");
            transition.setFromStateCode(oldProcess);
            transition.setToStateCode(newProcess);
            transition.setReasonCode("CERTIFICATION_PROCESSING");
            transition.setActorAccountId(actor);
            transition.setRequestId(RequestIdContext.current());
            transition.setOccurredAt(now);
            certificationTransitionMapper.insert(transition);
        }
    }

    private void appendQualificationTransitions(MerchantCertificationEntity item, String oldEffect, String newEffect,
                                                String oldProcess, String newProcess, Long actor, LocalDateTime now) {
        if (oldEffect == null || !oldEffect.equals(newEffect)) {
            MerchantCertificationStateTransitionEntity transition = new MerchantCertificationStateTransitionEntity();
            transition.setCertificationId(item.getId());
            transition.setStateDimensionCode("EFFECTIVENESS");
            transition.setFromStateCode(oldEffect);
            transition.setToStateCode(newEffect);
            transition.setReasonCode("CERTIFICATION_PROCESSING");
            transition.setActorAccountId(actor);
            transition.setRequestId(RequestIdContext.current());
            transition.setOccurredAt(now);
            certificationTransitionMapper.insert(transition);
        }
        if (oldProcess == null || !oldProcess.equals(newProcess)) {
            MerchantCertificationStateTransitionEntity transition = new MerchantCertificationStateTransitionEntity();
            transition.setCertificationId(item.getId());
            transition.setStateDimensionCode("PROCESSING_PROGRESS");
            transition.setFromStateCode(oldProcess);
            transition.setToStateCode(newProcess);
            transition.setReasonCode("CERTIFICATION_PROCESSING");
            transition.setActorAccountId(actor);
            transition.setRequestId(RequestIdContext.current());
            transition.setOccurredAt(now);
            certificationTransitionMapper.insert(transition);
        }
    }

    private void suspendQualification(Long merchantId, MerchantCertificationEntity subject,
                                      Long actor, LocalDateTime now) {
        MerchantCertificationEntity qualification = queryMapper.selectCurrentQualificationForUpdate(merchantId);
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
        createReviewerTodoWithKey("QUALIFICATION_SUBJECT_RECHECK", "资质主体依赖待重检", "主体认证已失效，资质适用性已暂停。", null,
                "MERCHANT_CERTIFICATION:QUALIFICATION_SUBJECT_RECHECK:SUSPENDED:v"
                        + qualification.getVersion() + ":" + qualification.getCertificationRef());
        auditSystem("QUALIFICATION_SUBJECT_GATE_SUSPENDED", "QUALIFICATION", qualification.getCertificationRef(),
                "SUBJECT_INVALIDATED", qualification.getCertificationRef(), actor);
    }

    private void markQualificationRecheckRequired(Long merchantId, MerchantCertificationEntity subject,
                                                  Long actor, LocalDateTime now) {
        MerchantCertificationEntity qualification = queryMapper.selectCurrentQualificationForUpdate(merchantId);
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
        createReviewerTodoWithKey("QUALIFICATION_SUBJECT_RECHECK", "资质主体依赖待人工重检", "主体已恢复，资质仍需人工重检。", null,
                "MERCHANT_CERTIFICATION:QUALIFICATION_SUBJECT_RECHECK:RECOVERED:v"
                        + qualification.getVersion() + ":" + qualification.getCertificationRef());
        auditSystem("QUALIFICATION_SUBJECT_GATE_RECHECK_REQUIRED", "QUALIFICATION", qualification.getCertificationRef(),
                "SUBJECT_RECOVERED", qualification.getCertificationRef(), actor);
    }

    private void appendGateHistory(MerchantCertificationEntity qualification, Long subjectId,
                                   Long subjectVersion, String before,
                                   String after, String trigger, String reason, Long actor, String source,
                                   LocalDateTime now, Long reviewId) {
        requiredAuditService.record(new AuditEvent(refGenerator.generate("evt"),
                "SYSTEM".equals(source) ? "SYSTEM" : "HUMAN", actor,
                "PLATFORM_CERT_REVIEWER".equals(source) ? source : null, null, null,
                "MERCHANT_QUALIFICATION_SUBJECT_GATE_CHANGED", "MERCHANT_QUALIFICATION_CERTIFICATION",
                qualification.getCertificationRef(), after, reason,
                "gate=" + before + "->" + after + ";trigger=" + trigger + ";subjectId=" + subjectId
                        + ";subjectVer=" + subjectVersion + ";reviewId=" + reviewId,
                null, null, null, "MERCHANT_QUALIFICATION_CERTIFICATION", qualification.getCertificationRef(), now));
    }

    private CertificationTarget resolveTarget(String submissionRef) {
        if (submissionRef == null || !EXTERNAL_REF.matcher(submissionRef).matches()) {
            throw ApiExceptions.notFound();
        }
        Long merchantId = queryMapper.selectMerchantIdByCertRef(submissionRef);
        MerchantEntity merchant = merchantId == null ? null : queryMapper.selectMerchantByIdForUpdate(merchantId);
        if (merchant == null) {
            throw ApiExceptions.notFound();
        }
        queryMapper.selectCurrentSubjectForUpdate(merchantId);
        queryMapper.selectCurrentQualificationForUpdate(merchantId);
        if (submissionRef.startsWith("scert_")) {
            MerchantCertificationEntity subject = queryMapper.selectSubjectByRefForUpdate(submissionRef);
            if (subject == null || !Boolean.TRUE.equals(subject.getCurrentMarker())) {
                throw ApiExceptions.notFound();
            }
            return CertificationTarget.subject(merchant, subject);
        }
        if (submissionRef.startsWith("qcert_")) {
            MerchantCertificationEntity qualification = queryMapper.selectQualificationByRefForUpdate(submissionRef);
            if (qualification == null || !Boolean.TRUE.equals(qualification.getCurrentMarker())) {
                throw ApiExceptions.notFound();
            }
            return CertificationTarget.qualification(merchant, qualification);
        }
        throw ApiExceptions.notFound();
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

    private void appendRegistrationAudit(MerchantEntity merchant, String from, String to, String reason,
                                         Long actor, IdempotencyGuard.Decision decision) {
        appendRegistrationAudit(merchant, from, to, reason, actor, decision, null);
    }

    private void appendRegistrationAudit(MerchantEntity merchant, String from, String to, String reason,
                                         Long actor, IdempotencyGuard.Decision decision, String note) {
        // Keep the complete note; encode the previous status in the event key instead of truncating the note.
        requiredAuditService.record(new AuditEvent("MRH:" + (from == null ? "NONE" : from) + ":" + refGenerator.generate("evt"),
                actor == null ? "SYSTEM" : "HUMAN", actor, null, null, null,
                "MERCHANT_REGISTRATION_STATE_CHANGED", "MERCHANT_REGISTRATION", merchant.getMerchantRef(), to,
                reason, note, null, null, decision.requestFingerprint(), "MERCHANT", merchant.getMerchantRef(),
                LocalDateTime.now(ZoneOffset.UTC)));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.MerchantTodoHandoverResultVO> handoverPendingCertificationTodos(
            SecurityPrincipal principal, MerchantTodoHandoverRequestDTO request, String idempotencyKey) {
        requireRole(principal, RoleCodes.PLATFORM_ADMIN);
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:todo-handover:" + request.getTargetReviewerAccountRef(), idempotencyKey, request);
        if (decision.replayed()) {
            return new ServiceResult<>(new MerchantCertificationViews.MerchantTodoHandoverResultVO(
                    request.getTargetReviewerAccountRef(), 0, 0, List.of()), true);
        }
        TodoItemMapper todoItemMapper = todoItemMapperProvider == null ? null : todoItemMapperProvider.getIfAvailable();
        if (todoItemMapper == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Long targetAccountId = queryMapper.selectActiveReviewerAccountIdByRef(
                request.getTargetReviewerAccountRef(), now);
        if (targetAccountId == null) {
            throw ApiExceptions.businessPrecondition("REVIEWER_NOT_AUTHORIZED");
        }
        List<TodoItem> legacyTodos = todoItemMapper.selectLegacyPendingMerchantTodosForUpdate(now);
        int transferredCount = 0;
        int createdCount = 0;
        List<String> sampleRefs = new ArrayList<>();
        String reasonBase = request.getReasonSummary().trim();
        for (TodoItem old : legacyTodos) {
            if (targetAccountId.equals(old.getAssigneeAccountId())) {
                continue;
            }
            if (todoItemMapper.markTransferred(old.getId(), old.getVersion(), now) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            String resourceRef = extractTrailingRef(old.getSourceEventKey(), old.getTodoRef());
            String handoverKey = "MERCHANT_CERTIFICATION:HANDOVER:" + old.getTodoRef() + ":" + resourceRef;
            String newTodoRef = todoService.createRequired(new TodoService.TodoCommand(
                    targetAccountId, old.getOrganizerId(), old.getMarketId(), handoverKey,
                    old.getTodoTypeCode(), old.getTitle(), old.getSummary(), old.getDueAt()));
            requiredAuditService.record(new AuditEvent(
                    refGenerator.generate("evt"), "HUMAN", principal.accountId(), RoleCodes.PLATFORM_ADMIN,
                    old.getOrganizerId(), old.getMarketId(), "TODO_HANDOVER", "TODO", old.getTodoRef(),
                    "SUCCESS", "REVIEWER_HANDOVER",
                    trim(reasonBase + " [from:" + old.getAssigneeAccountId() + "->to:" + targetAccountId + "]", 500),
                    null, null, null, "TODO", newTodoRef, now));
            transferredCount++;
            createdCount++;
            if (sampleRefs.size() < 10) {
                sampleRefs.add(newTodoRef);
            }
        }
        requiredAuditService.record(new AuditEvent(
                refGenerator.generate("evt"), "HUMAN", principal.accountId(), RoleCodes.PLATFORM_ADMIN,
                null, null, "MERCHANT_TODO_HANDOVER_COMPLETED", "REVIEWER_ACCOUNT",
                request.getTargetReviewerAccountRef(), "SUCCESS", "REVIEWER_HANDOVER",
                trim(reasonBase + " (transferred=" + transferredCount + ")", 500),
                decision.scope(), decision.keyHash(), decision.requestFingerprint(),
                "REVIEWER_ACCOUNT", request.getTargetReviewerAccountRef(), now));
        return new ServiceResult<>(new MerchantCertificationViews.MerchantTodoHandoverResultVO(
                request.getTargetReviewerAccountRef(), transferredCount, createdCount, List.copyOf(sampleRefs)), false);
    }

    private String extractTrailingRef(String sourceEventKey, String fallbackRef) {
        if (sourceEventKey == null || sourceEventKey.isBlank()) {
            return fallbackRef;
        }
        int idx = sourceEventKey.lastIndexOf(':');
        if (idx >= 0 && idx + 1 < sourceEventKey.length()) {
            return sourceEventKey.substring(idx + 1);
        }
        return fallbackRef;
    }

    private void createReviewerTodo(String type, String title, String summary, LocalDateTime dueAt,
                                    String resourceRef, Long sourceAccountId) {
        createReviewerTodoWithKey(type, title, summary, dueAt,
                "MERCHANT_CERTIFICATION:" + type + ":" + resourceRef);
    }

    private void createReviewerTodoWithKey(String type, String title, String summary, LocalDateTime dueAt,
                                           String sourceEventKey) {
        Long reviewer = queryMapper.selectReviewerAccountId(LocalDateTime.now(ZoneOffset.UTC));
        if (reviewer == null) {
            throw ApiExceptions.requiredTodoUnavailable();
        }
        todoService.createRequired(new TodoService.TodoCommand(reviewer, null, null,
                sourceEventKey, type, title, trim(summary, 500), dueAt));
    }

    private Long createPlatformAdminTodo(String type, String title, String summary, LocalDateTime dueAt,
                                         String resourceRef, Long version) {
        Long admin = queryMapper.selectPlatformAdminAccountId(LocalDateTime.now(ZoneOffset.UTC));
        if (admin == null) {
            throw ApiExceptions.requiredTodoUnavailable();
        }
        String eventKey = version == null
                ? "MERCHANT_CERTIFICATION:" + type + ":" + resourceRef
                : "MERCHANT_CERTIFICATION:" + type + ":v" + version + ":" + resourceRef;
        todoService.createRequired(new TodoService.TodoCommand(admin, null, null,
                eventKey, type, title, trim(summary, 500), dueAt));
        return admin;
    }

    private void createMerchantTodo(Long merchantAccountId, String type, String title, String summary,
                                    LocalDateTime dueAt, String resourceRef, Long version) {
        if (merchantAccountId == null) {
            throw ApiExceptions.requiredTodoUnavailable();
        }
        todoService.createRequired(new TodoService.TodoCommand(merchantAccountId, null, null,
                "MERCHANT_CERTIFICATION:" + type + ":" + resourceRef + ":v" + version,
                type, title, trim(summary, 500), dueAt));
    }

    private List<MerchantCertificationViews.MaterialItemVO> groupMaterials(List<MerchantMaterialFileRecord> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<String, MerchantMaterialFileRecord> heads = new java.util.LinkedHashMap<>();
        Map<String, List<MerchantCertificationViews.MaterialFileVO>> filesByMaterial = new java.util.LinkedHashMap<>();
        List<Long> materialIds = new ArrayList<>();
        for (MerchantMaterialFileRecord row : rows) {
            if (heads.putIfAbsent(row.getMaterialRef(), row) == null && row.getMaterialId() != null) {
                materialIds.add(row.getMaterialId());
            }
            List<MerchantCertificationViews.MaterialFileVO> files = filesByMaterial.computeIfAbsent(
                    row.getMaterialRef(), ignored -> new ArrayList<>());
            if (row.getFileRef() != null) {
                files.add(new MerchantCertificationViews.MaterialFileVO(
                        row.getFileRef(), row.getObjectMime(), row.getObjectSizeBytes(), row.getObjectSha256()));
            }
        }
        Map<Long, Map<String, String>> structuredByMaterialId = new java.util.HashMap<>();
        if (!materialIds.isEmpty()) {
            List<MaterialStructuredFieldEntity> fields = structuredFieldMapper.selectList(
                    new QueryWrapper<MaterialStructuredFieldEntity>()
                            .in("merchant_material_id", materialIds)
                            .orderByAsc("structured_field_id"));
            if (fields != null) {
                for (MaterialStructuredFieldEntity field : fields) {
                    structuredByMaterialId
                            .computeIfAbsent(field.getMerchantMaterialId(), ignored -> new TreeMap<>())
                            .put(field.getFieldCode(), field.getFieldValueSummary());
                }
            }
        }
        List<MerchantCertificationViews.MaterialItemVO> result = new ArrayList<>(heads.size());
        for (Map.Entry<String, MerchantMaterialFileRecord> entry : heads.entrySet()) {
            MerchantMaterialFileRecord head = entry.getValue();
            Map<String, String> structured = head.getMaterialId() == null
                    ? Map.of()
                    : Map.copyOf(structuredByMaterialId.getOrDefault(head.getMaterialId(), Map.of()));
            result.add(new MerchantCertificationViews.MaterialItemVO(
                    head.getMaterialRef(), head.getMaterialCode(), head.getMaterialVersion(),
                    head.getApplicabilityCode(), List.copyOf(filesByMaterial.getOrDefault(entry.getKey(), List.of())),
                    structured));
        }
        return List.copyOf(result);
    }

    private void attachLatestReview(MerchantCertificationViews.CertificationCurrentVO vo,
                                    Long subjectId, Long qualificationId) {
        List<CertificationReviewEntity> reviews = subjectId != null
                ? reviewMapper.selectList(new QueryWrapper<CertificationReviewEntity>()
                        .eq("certification_id", subjectId)
                        .orderByDesc("created_at", "certification_review_id")
                        .last("LIMIT 1"))
                : reviewMapper.selectList(new QueryWrapper<CertificationReviewEntity>()
                        .eq("certification_id", qualificationId)
                        .orderByDesc("created_at", "certification_review_id")
                        .last("LIMIT 1"));
        if (reviews != null && !reviews.isEmpty()) {
            CertificationReviewEntity latest = reviews.get(0);
            if (vo.getDecisionReason() == null) {
                vo.setDecisionReason(latest.getReasonSummary());
            }
            vo.setCorrectionScope(latest.getCorrectionScope());
            vo.setRectificationDueAt(latest.getRectificationDueAt());
        }
    }

    private MerchantCertificationViews.MerchantSummaryItemVO toSummaryItem(MerchantSummaryRecord row) {
        MerchantCertificationViews.MerchantSummaryItemVO vo = new MerchantCertificationViews.MerchantSummaryItemVO();
        vo.setMerchantRef(row.getMerchantRef());
        vo.setMerchantTypeCode(row.getMerchantTypeCode());
        vo.setRegistrationIdentitySummary(row.getRegistrationIdentitySummary());
        vo.setRegistrationStatusCode(row.getRegistrationStatusCode());
        vo.setRegistrationVersion(row.getRegistrationVersion());
        vo.setRegistrationCompletedAt(row.getRegistrationCompletedAt());
        vo.setCreatedAt(row.getCreatedAt());
        vo.setUpdatedAt(row.getUpdatedAt());
        vo.setSubjectSubmissionRef(row.getSubjectSubmissionRef());
        vo.setSubjectEffectStatusCode(row.getSubjectEffectStatusCode());
        vo.setSubjectProcessStatusCode(row.getSubjectProcessStatusCode());
        vo.setSubjectVersion(row.getSubjectVersion());
        vo.setQualificationSubmissionRef(row.getQualificationSubmissionRef());
        vo.setQualificationEffectStatusCode(row.getQualificationEffectStatusCode());
        vo.setQualificationProcessStatusCode(row.getQualificationProcessStatusCode());
        vo.setQualificationVersion(row.getQualificationVersion());
        vo.setAssignedReviewerRef(row.getAssignedReviewerRef());
        vo.setAssignedReviewerLogin(row.getAssignedReviewerLogin());
        return vo;
    }

    private void audit(SecurityPrincipal principal, String role, String action, String targetType, String targetRef,
                       String result, String reason, IdempotencyGuard.Decision decision, String resourceRef) {
        requiredAuditService.record(new AuditEvent(refGenerator.generate("evt"), "HUMAN", principal.accountId(), role,
                null, null, action, targetType, targetRef, result, reason, null,
                decision == null ? null : decision.scope(),
                decision == null ? null : decision.keyHash(),
                decision == null ? null : decision.requestFingerprint(),
                targetType, resourceRef, LocalDateTime.now(ZoneOffset.UTC)));
    }

    private void auditSystem(String action, String targetType, String targetRef, String reason, String resourceRef, Long actor) {
        requiredAuditService.record(new AuditEvent(refGenerator.generate("evt"), "SYSTEM", actor, null,
                null, null, action, targetType, targetRef, "SUCCESS", reason, null,
                null, null, null, targetType, resourceRef, LocalDateTime.now(ZoneOffset.UTC)));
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

    private MerchantCertificationViews.CertificationCurrentVO toCurrent(MerchantCertificationEntity item, boolean ignored) {
        MerchantCertificationViews.CertificationCurrentVO vo = new MerchantCertificationViews.CertificationCurrentVO();
        vo.setSubmissionRef(item.getCertificationRef());
        vo.setCertificationTypeCode("SUBJECT");
        vo.setCertificationVersion(item.getCertificationVersion());
        vo.setCurrentEffectStatusCode(item.getCurrentEffectStatusCode());
        vo.setProcessKindCode(item.getProcessKindCode());
        vo.setProcessStatusCode(item.getProcessStatusCode());
        vo.setDecisionCode(item.getDecisionCode());
        vo.setDecisionReason(item.getDecisionReason());
        vo.setEffectiveAt(item.getEffectiveAt());
        vo.setExpiresAt(item.getExpiresAt());
        vo.setVersion(item.getVersion());
        return vo;
    }

    private MerchantCertificationViews.CertificationCurrentVO toCurrent(MerchantCertificationEntity item) {
        MerchantCertificationViews.CertificationCurrentVO vo = new MerchantCertificationViews.CertificationCurrentVO();
        vo.setSubmissionRef(item.getCertificationRef());
        vo.setCertificationTypeCode("QUALIFICATION");
        vo.setCertificationVersion(item.getCertificationVersion());
        vo.setCurrentEffectStatusCode(item.getCurrentEffectStatusCode());
        vo.setProcessKindCode(item.getProcessKindCode());
        vo.setProcessStatusCode(item.getProcessStatusCode());
        vo.setDecisionCode(item.getDecisionCode());
        vo.setDecisionReason(item.getDecisionReason());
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
        MerchantCertificationEntity certification = certificationMapper.selectById(task.getCertificationId());
        if (certification != null) {
            vo.setSubmissionRef(certification.getCertificationRef());
        }
        vo.setTaskTypeCode(task.getTaskTypeCode());
        vo.setTaskStatusCode(task.getTaskStatusCode());
        vo.setVersion(task.getVersion());
        vo.setFailureReason(task.getFailureReason());
        vo.setCreatedAt(task.getCreatedAt());
        vo.setCompletedAt(task.getCompletedAt());
        List<AiAssistanceResultEntity> results = aiResultMapper.selectList(
                new QueryWrapper<AiAssistanceResultEntity>()
                        .eq("ai_processing_task_id", task.getId())
                        .orderByDesc("generated_at", "ai_assistance_result_id")
                        .last("LIMIT 1"));
        if (!results.isEmpty()) {
            AiAssistanceResultEntity result = results.get(0);
            vo.setProviderCode(result.getProviderCode());
            vo.setCandidateResultJson(result.getCandidateResultJson());
            vo.setConfidence(result.getConfidence());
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

    private MerchantCertificationViews.OcrPrefilledFieldsVO extractPrefilledFields(String candidateJson) {
        MerchantCertificationViews.OcrPrefilledFieldsVO vo = new MerchantCertificationViews.OcrPrefilledFieldsVO();
        if (candidateJson == null || candidateJson.isBlank()) {
            return vo;
        }
        try {
            JsonNode root = JSON.readTree(candidateJson);
            JsonNode fields = findFieldsNode(root);
            if (fields == null || !fields.isObject()) {
                return vo;
            }
            vo.setName(readText(fields, "name"));
            vo.setDocumentNumber(readText(fields, "document_number"));
            vo.setHolder(readText(fields, "holder"));
            vo.setAddress(readText(fields, "address"));
            vo.setBusinessScope(readText(fields, "business_scope"));
            vo.setValidFrom(readText(fields, "valid_from"));
            vo.setValidUntil(readText(fields, "valid_until"));
            JsonNode longTermNode = fields.get("long_term");
            if (longTermNode != null && longTermNode.isBoolean()) {
                vo.setLongTerm(longTermNode.booleanValue());
            }
            vo.setIssuingAuthority(readText(fields, "issuing_authority"));
        } catch (Exception ignored) {
            return vo;
        }
        return vo;
    }

    private JsonNode findFieldsNode(JsonNode root) {
        if (root == null || root.isMissingNode() || root.isNull()) {
            return null;
        }
        if (root.isArray()) {
            for (JsonNode item : root) {
                JsonNode f = item.path("result").path("fields");
                if (f.isObject()) {
                    return f;
                }
            }
            return null;
        }
        if (root.isObject()) {
            if (root.path("fields").isObject()) {
                return root.get("fields");
            }
            if (root.path("result").path("fields").isObject()) {
                return root.path("result").get("fields");
            }
            if (root.has("name") || root.has("document_number") || root.has("holder")
                    || root.has("address") || root.has("business_scope")) {
                return root;
            }
        }
        return null;
    }

    private String readText(JsonNode node, String key) {
        JsonNode child = node.get(key);
        if (child == null || child.isNull() || !child.isTextual()) {
            return null;
        }
        String text = child.asText().trim();
        return text.isEmpty() ? null : text;
    }

    private boolean hasAnyPrefilledValue(MerchantCertificationViews.OcrPrefilledFieldsVO vo) {
        return vo != null && (vo.getName() != null || vo.getDocumentNumber() != null || vo.getHolder() != null
                || vo.getAddress() != null || vo.getBusinessScope() != null || vo.getValidFrom() != null
                || vo.getValidUntil() != null || Boolean.TRUE.equals(vo.getLongTerm())
                || vo.getIssuingAuthority() != null);
    }

    private void triggerAutoAiTaskQuietly(SecurityPrincipal principal, String submissionRef) {
        try {
            AiTaskCreateRequestDTO req = new AiTaskCreateRequestDTO();
            req.setTaskTypeCode("RULE_ASSISTANCE");
            createAiTaskInternal(principal, submissionRef, req, "auto-onboarding-" + submissionRef, false);
        } catch (Exception exception) {
            log.warn("自动入驻 AI 辅助任务未完成，转由审核员人工核对: submissionRef={}, reason={}",
                    submissionRef, exception.getMessage());
        }
    }

    private CertificationSubmissionRequestDTO wrapSubmission(String processKindCode, Boolean agencyProofRequired,
                                                             List<CertificationMaterialRequestDTO> materials,
                                                             String correctionNote) {
        CertificationSubmissionRequestDTO dto = new CertificationSubmissionRequestDTO();
        dto.setProcessKindCode(processKindCode);
        dto.setAgencyProofRequired(agencyProofRequired);
        dto.setMaterials(materials);
        dto.setCorrectionNote(correctionNote);
        return dto;
    }

    private String resolveNextProcessKind(Object current) {
        if (current == null) {
            return "FIRST";
        }
        String status = current instanceof MerchantCertificationEntity s
                ? s.getProcessStatusCode() : ((MerchantCertificationEntity) current).getProcessStatusCode();
        String effect = current instanceof MerchantCertificationEntity s
                ? s.getCurrentEffectStatusCode() : ((MerchantCertificationEntity) current).getCurrentEffectStatusCode();
        if ("CORRECTION_REQUIRED".equals(status)) {
            return "CORRECTION";
        }
        if ("CLOSED".equals(status)) {
            return "APPROVED_VALID".equals(effect) ? "NORMAL_UPDATE" : "REAUTHENTICATION";
        }
        throw ApiExceptions.businessPrecondition("CERTIFICATION_CASE_ALREADY_IN_REVIEW");
    }

    private String buildOnboardingGuidance(String registrationStatusCode, boolean duplicate) {
        if (duplicate || "IDENTITY_OWNERSHIP_DISPUTED".equals(registrationStatusCode)) {
            return "入驻材料已完整保存，但检测到主体证照识别码与平台已有商户重复，已自动转交平台管理员核实主体归属争议。";
        }
        return "入驻基础信息、主体认证与经营资质已一次性提交，正在等待平台认证审核员一页核验。";
    }

    private CertificationReviewRequestDTO toStageReviewRequest(
            WorkbenchReviewDecisionRequestDTO.StageDecisionDTO stage, boolean qualification) {
        CertificationReviewRequestDTO req = new CertificationReviewRequestDTO();
        req.setExpectedVersion(stage.getExpectedVersion());
        req.setConclusionCode(stage.getConclusionCode());
        req.setReasonSummary(stage.getReasonSummary());
        String scope = stage.getCorrectionScope();
        if (qualification && "APPROVED".equals(stage.getConclusionCode())
                && Boolean.TRUE.equals(stage.getExemptFixedLicenses())) {
            scope = "NOT_APPLICABLE:MAT-FQ-001,NOT_APPLICABLE:MAT-FQ-002,NOT_APPLICABLE:MAT-FQ-003";
        }
        req.setCorrectionScope(scope);
        req.setRectificationDueAt(stage.getRectificationDueAt());
        req.setExistingBasisStillValid(stage.getExistingBasisStillValid());
        req.setInvalidationReasonCode(stage.getInvalidationReasonCode());
        return req;
    }

    private List<MerchantCertificationViews.FieldComparisonVO> buildFieldComparisons(
            MerchantEntity merchant,
            MerchantCertificationViews.CertificationCurrentVO subject,
            MerchantCertificationViews.CertificationCurrentVO qualification,
            List<MerchantCertificationViews.AiTaskVO> aiTasks) {
        Map<String, String> subjectFields = collectStructuredFields(subject);
        Map<String, String> qualFields = collectStructuredFields(qualification);
        MerchantCertificationViews.AiTaskVO subjectTask = subject == null ? null : aiTasks.stream()
                .filter(t -> subject.getSubmissionRef().equals(t.getSubmissionRef())).findFirst().orElse(null);
        MerchantCertificationViews.AiTaskVO qualTask = qualification == null ? null : aiTasks.stream()
                .filter(t -> qualification.getSubmissionRef().equals(t.getSubmissionRef())).findFirst().orElse(null);
        MerchantCertificationViews.OcrPrefilledFieldsVO subjectAi = subjectTask == null
                ? new MerchantCertificationViews.OcrPrefilledFieldsVO()
                : extractPrefilledFields(subjectTask.getCandidateResultJson());
        MerchantCertificationViews.OcrPrefilledFieldsVO qualAi = qualTask == null
                ? new MerchantCertificationViews.OcrPrefilledFieldsVO()
                : extractPrefilledFields(qualTask.getCandidateResultJson());
        List<MerchantCertificationViews.FieldComparisonVO> rows = new ArrayList<>();
        String subjectTaskRef = subjectTask == null ? null : subjectTask.getTaskRef();
        String qualTaskRef = qualTask == null ? null : qualTask.getTaskRef();

        addComparison(rows, "SUBJECT", "name", "主体/商户名称",
                firstNonBlank(subjectFields.get("FS_NAME_SUMMARY"), merchant.getRegistrationIdentitySummary()),
                subjectAi.getName(), subjectTaskRef);
        addComparison(rows, "SUBJECT", "document_number", "统一社会信用代码/证照号",
                firstNonBlank(subjectFields.get("FS_IDENTITY_CODE_SUMMARY"), subjectFields.get("VQ_DOCUMENT_NUMBER_SUMMARY")),
                subjectAi.getDocumentNumber(), subjectTaskRef);
        addComparison(rows, "SUBJECT", "holder", "法定代表人/经营者",
                firstNonBlank(subjectFields.get("FS_LEGAL_REPRESENTATIVE_SUMMARY"),
                        subjectFields.get("FS_OPERATOR_SUMMARY"), subjectFields.get("VS_HOLDER_SUMMARY")),
                subjectAi.getHolder(), subjectTaskRef);
        addComparison(rows, "SUBJECT", "address", "经营场所/住所",
                firstNonBlank(subjectFields.get("FS_ADDRESS_SUMMARY"), subjectFields.get("VQ_LOCATION_TIME_JURISDICTION_SUMMARY")),
                subjectAi.getAddress(), subjectTaskRef);
        addComparison(rows, "SUBJECT", "business_scope", "主体经营范围",
                subjectFields.get("FS_BUSINESS_SCOPE_SUMMARY"),
                subjectAi.getBusinessScope(), subjectTaskRef);
        addComparison(rows, "SUBJECT", "validity", "主体证照有效期",
                subjectFields.get("FS_REGISTRATION_STATUS"),
                formatAiValidity(subjectAi), subjectTaskRef);
        addComparison(rows, "SUBJECT", "issuing_authority", "主体发证机关",
                firstNonBlank(subjectFields.get("FS_ISSUING_AUTHORITY_SUMMARY"), subjectFields.get("VQ_ISSUING_AUTHORITY_SUMMARY")),
                subjectAi.getIssuingAuthority(), subjectTaskRef);

        addComparison(rows, "QUALIFICATION", "document_number", "食品经营许可/备案/登记卡号",
                firstNonBlank(qualFields.get("FQ_LICENSE_NUMBER_SUMMARY"), qualFields.get("FQ_FOOD_LICENSE_SUMMARY"),
                        qualFields.get("FQ_PREPACKAGED_FOOD_FILING_SUMMARY"), qualFields.get("VQ_REGISTRATION_CARD_SUMMARY")),
                qualAi.getDocumentNumber(), qualTaskRef);
        addComparison(rows, "QUALIFICATION", "name", "经营资质主体名称",
                firstNonBlank(subjectFields.get("FS_NAME_SUMMARY"), merchant.getRegistrationIdentitySummary()),
                qualAi.getName(), qualTaskRef);
        addComparison(rows, "QUALIFICATION", "business_scope", "核准经营项目/范围",
                firstNonBlank(qualFields.get("FQ_BUSINESS_SCOPE_SUMMARY"),
                        qualFields.get("FQ_MINIMUM_QUALIFICATION_SUMMARY"),
                        qualFields.get("VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY")),
                qualAi.getBusinessScope(), qualTaskRef);
        addComparison(rows, "QUALIFICATION", "validity", "经营资质有效期",
                firstNonBlank(qualFields.get("FQ_VALIDITY_SUMMARY"), qualFields.get("VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY")),
                formatAiValidity(qualAi), qualTaskRef);
        addComparison(rows, "QUALIFICATION", "issuing_authority", "发证/备案机关",
                qualFields.get("FQ_ISSUING_AUTHORITY_SUMMARY"),
                qualAi.getIssuingAuthority(), qualTaskRef);
        return List.copyOf(rows);
    }

    private Map<String, String> collectStructuredFields(MerchantCertificationViews.CertificationCurrentVO current) {
        Map<String, String> merged = new TreeMap<>();
        if (current == null || current.getMaterials() == null) {
            return merged;
        }
        for (MerchantCertificationViews.MaterialItemVO mat : current.getMaterials()) {
            if (mat.structuredFields() != null) {
                merged.putAll(mat.structuredFields());
            }
        }
        return merged;
    }

    private void addComparison(List<MerchantCertificationViews.FieldComparisonVO> rows,
                               String stage, String key, String label,
                               String merchantValue, String aiValue, String sourceTaskRef) {
        String m = merchantValue == null || merchantValue.isBlank() ? null : merchantValue.trim();
        String a = aiValue == null || aiValue.isBlank() ? null : aiValue.trim();
        if (m == null && a == null) {
            return;
        }
        String status;
        if (m != null && a != null) {
            boolean matched;
            if (STRICT_IDENTIFIER_COMPARISON_KEYS.contains(key)) {
                matched = m.equals(a);
            } else {
                String nm = normalizeCompareText(m);
                String na = normalizeCompareText(a);
                matched = nm.equals(na)
                        || (na.length() >= 4 && nm.contains(na))
                        || (nm.length() >= 4 && na.contains(nm));
            }
            status = matched ? "MATCH" : "MISMATCH";
        } else if (m != null) {
            status = sourceTaskRef == null ? "UNAVAILABLE" : "AI_MISSING";
        } else {
            status = "MERCHANT_MISSING";
        }
        rows.add(new MerchantCertificationViews.FieldComparisonVO(stage, key, label, m, a, status, sourceTaskRef));
    }

    private String normalizeCompareText(String text) {
        return text.replaceAll("[\\s　,，。.;；:：()（）\\-—]+", "").toLowerCase(java.util.Locale.ROOT);
    }

    private String formatAiValidity(MerchantCertificationViews.OcrPrefilledFieldsVO ai) {
        if (ai == null) {
            return null;
        }
        if (Boolean.TRUE.equals(ai.getLongTerm())) {
            return "长期";
        }
        if (ai.getValidFrom() != null && ai.getValidUntil() != null) {
            return ai.getValidFrom() + " 至 " + ai.getValidUntil();
        }
        return ai.getValidUntil() != null ? ai.getValidUntil() : ai.getValidFrom();
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    private record OnboardingTxResult(MerchantCertificationViews.MerchantOnboardingSubmitVO view,
                                      boolean replayed,
                                      String newSubjectRef,
                                      String newQualificationRef) { }

    private record PreparedAiTask(AiProcessingTaskEntity task, MerchantEntity merchant,
                                  List<CertificateAiClient.Input> inputs, boolean replayed) { }

    private record CertificationMaterialPlan(List<CertificationMaterialRequestDTO> materials) {
    }

    private record CertificationTarget(MerchantEntity merchant, MerchantCertificationEntity subject,
                                        MerchantCertificationEntity qualification) {
        private static CertificationTarget subject(MerchantEntity merchant, MerchantCertificationEntity subject) {
            return new CertificationTarget(merchant, subject, null);
        }

        private static CertificationTarget qualification(MerchantEntity merchant, MerchantCertificationEntity qualification) {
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
