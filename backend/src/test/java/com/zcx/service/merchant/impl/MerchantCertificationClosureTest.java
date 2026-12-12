package com.zcx.service.merchant.impl;

import com.zcx.common.exception.BusinessException;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.merchant.CertificationMaterialRequestDTO;
import com.zcx.domain.dto.merchant.CertificationRectificationRequestDTO;
import com.zcx.domain.dto.merchant.CertificationReviewRequestDTO;
import com.zcx.domain.dto.merchant.MerchantOnboardingSubmitRequestDTO;
import com.zcx.domain.dto.merchant.MerchantQueryDTO;
import com.zcx.domain.dto.merchant.MerchantRegistrationRequestDTO;
import com.zcx.domain.dto.merchant.MerchantTodoHandoverRequestDTO;
import com.zcx.domain.dto.merchant.OnboardingOcrPrefillRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchAssignRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchReportDisputeRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchReviewDecisionRequestDTO;
import com.zcx.domain.entity.file.FileMetadataEntity;
import com.zcx.domain.entity.merchant.AiAssistanceResultEntity;
import com.zcx.domain.entity.merchant.AiProcessingTaskEntity;
import com.zcx.domain.entity.merchant.CertificationMaterialEntity;
import com.zcx.domain.entity.merchant.CertificationReviewEntity;
import com.zcx.domain.entity.merchant.MaterialStructuredFieldEntity;
import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.domain.entity.merchant.MerchantCertificationEntity;
import com.zcx.domain.entity.merchant.MerchantCertificationStateTransitionEntity;
import com.zcx.domain.entity.notice.TodoItem;
import com.zcx.domain.query.merchant.ActiveReviewerRecord;
import com.zcx.mapper.notice.TodoItemMapper;
import com.zcx.domain.query.merchant.MerchantMaterialFileRecord;
import com.zcx.domain.query.merchant.MerchantSummaryRecord;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.domain.vo.merchant.MerchantCertificationViews;
import com.zcx.mapper.file.CertificationMaterialFileLinkMapper;
import com.zcx.mapper.file.FileMetadataMapper;
import com.zcx.mapper.merchant.AiAssistanceResultMapper;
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
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.file.CertificationFileService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.identity.impl.CurrentContextServiceImpl;
import com.zcx.service.merchant.MerchantCertificationService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MerchantCertificationClosureTest {

    private static final String MERCHANT_REF = "mer_0123456789abcdef0123456789abcdef";
    private static final String SUB_REF = "scert_0123456789abcdef0123456789abcdef";
    private static final String FILE_REF = "obj_0123456789abcdef0123456789abcdef";
    private static final SecurityPrincipal MERCHANT_PRINCIPAL = new SecurityPrincipal(101L, "acct_mer", "fam_1");
    private static final SecurityPrincipal OTHER_MERCHANT = new SecurityPrincipal(102L, "acct_mer2", "fam_2");
    private static final SecurityPrincipal REVIEWER_PRINCIPAL = new SecurityPrincipal(201L, "acct_rev", "fam_3");
    private static final SecurityPrincipal ADMIN_PRINCIPAL = new SecurityPrincipal(301L, "acct_adm", "fam_4");
    private static final SecurityPrincipal ORGANIZER_PRINCIPAL = new SecurityPrincipal(401L, "acct_org", "fam_5");

    private ScopeGuard scopeGuard;
    private IdempotencyGuard idempotencyGuard;
    private MerchantMapper merchantMapper;
    private MerchantCertificationMapper certificationMapper;
    private MerchantCertificationStateTransitionMapper certificationTransitionMapper;
    private CertificationMaterialMapper materialMapper;
    private MaterialStructuredFieldMapper structuredFieldMapper;
    private CertificationReviewMapper reviewMapper;
    private AiProcessingTaskMapper aiTaskMapper;
    private AiAssistanceResultMapper aiResultMapper;
    private MerchantCertificationQueryMapper queryMapper;
    private FileMetadataMapper fileMetadataMapper;
    private CertificateAiClient certificateAiClient;
    private RequiredAuditService requiredAuditService;
    private TodoService todoService;
    private TodoItemMapper todoItemMapper;
    private PostCommitSupportService postCommitSupportService;
    private MerchantCertificationServiceImpl service;

    @BeforeEach
    void setUp() {
        scopeGuard = mock(ScopeGuard.class);
        idempotencyGuard = mock(IdempotencyGuard.class);
        merchantMapper = mock(MerchantMapper.class);
        certificationMapper = mock(MerchantCertificationMapper.class);
        certificationTransitionMapper = mock(MerchantCertificationStateTransitionMapper.class);
        materialMapper = mock(CertificationMaterialMapper.class);
        structuredFieldMapper = mock(MaterialStructuredFieldMapper.class);
        reviewMapper = mock(CertificationReviewMapper.class);
        aiTaskMapper = mock(AiProcessingTaskMapper.class);
        aiResultMapper = mock(AiAssistanceResultMapper.class);
        queryMapper = mock(MerchantCertificationQueryMapper.class);
        fileMetadataMapper = mock(FileMetadataMapper.class);
        certificateAiClient = mock(CertificateAiClient.class);
        requiredAuditService = mock(RequiredAuditService.class);
        todoService = mock(TodoService.class);
        todoItemMapper = mock(TodoItemMapper.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<TodoItemMapper> todoItemMapperProvider = mock(ObjectProvider.class);
        when(todoItemMapperProvider.getIfAvailable()).thenReturn(todoItemMapper);
        postCommitSupportService = mock(PostCommitSupportService.class);

        service = new MerchantCertificationServiceImpl(
                scopeGuard, idempotencyGuard, new ExternalRefGenerator(),
                merchantMapper, certificationMapper,
                certificationTransitionMapper, materialMapper,
                structuredFieldMapper, reviewMapper, aiTaskMapper,
                mock(AiTaskInputMapper.class), aiResultMapper, queryMapper,
                mock(CertificationFileService.class), requiredAuditService, todoService, todoItemMapperProvider,
                postCommitSupportService, mock(CertificationMaterialFileLinkMapper.class),
                fileMetadataMapper, certificateAiClient,
                mock(PlatformTransactionManager.class), "food-market-platform-private");

        when(scopeGuard.resolveApprovedRole(101L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        when(scopeGuard.resolveApprovedRole(102L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        when(scopeGuard.resolveApprovedRole(201L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.PLATFORM_CERT_REVIEWER, List.of(), List.of()));
        when(scopeGuard.resolveApprovedRole(301L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.PLATFORM_ADMIN, List.of(), List.of()));
        when(scopeGuard.resolveApprovedRole(401L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of()));
        when(idempotencyGuard.begin(anyString(), anyString(), any()))
                .thenReturn(new IdempotencyGuard.Decision("scope", "hash", "fp", false, null));
    }

    @Test
    void currentContextResolvesOwnMerchantRefForFoodMerchantOnly() {
        @SuppressWarnings("unchecked")
        ObjectProvider<ScopeGuard> guardProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<MerchantCertificationQueryMapper> mapperProvider = mock(ObjectProvider.class);
        when(guardProvider.getIfAvailable()).thenReturn(scopeGuard);
        when(mapperProvider.getIfAvailable()).thenReturn(queryMapper);
        when(scopeGuard.resolveRole(101L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        when(scopeGuard.resolveRole(301L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.PLATFORM_ADMIN, List.of(), List.of()));

        MerchantEntity merchant = merchantEntity();
        when(queryMapper.selectMerchantByAccount(101L)).thenReturn(merchant);

        CurrentContextServiceImpl contextService = new CurrentContextServiceImpl(guardProvider, mapperProvider);
        IdentityViews.CurrentContext merchantCtx = contextService.resolve(101L, "acct_mer");
        IdentityViews.CurrentContext adminCtx = contextService.resolve(301L, "acct_adm");

        assertEquals(MERCHANT_REF, merchantCtx.merchantRef());
        assertNull(adminCtx.merchantRef());
        verify(queryMapper, never()).selectMerchantByAccount(301L);
    }

    @Test
    void registerMerchantAssignsTodoToPlatformAdminInsteadOfReviewer() {
        when(queryMapper.selectMerchantByAccountForUpdate(101L)).thenReturn(null);
        when(merchantMapper.insert(any(MerchantEntity.class))).thenReturn(1);
        when(queryMapper.selectPlatformAdminAccountId(any(LocalDateTime.class))).thenReturn(301L);

        MerchantRegistrationRequestDTO req = new MerchantRegistrationRequestDTO();
        req.setMerchantTypeCode("FIXED_FOOD_MERCHANT");
        req.setIdentitySummary("测试食品商户");
        req.setIdentityValue("91330100TEST0001");

        service.registerMerchant(MERCHANT_PRINCIPAL, req, "idem-reg");

        verify(todoService).createRequired(argThat(cmd ->
                Long.valueOf(301L).equals(cmd.assigneeAccountId())
                        && "MERCHANT_REGISTRATION_REVIEW".equals(cmd.todoTypeCode())));
        verify(postCommitSupportService).schedule(argThat(evt ->
                evt.notifications().size() == 2
                        && evt.notifications().stream().anyMatch(n -> Long.valueOf(101L).equals(n.recipientAccountId()))
                        && evt.notifications().stream().anyMatch(n -> Long.valueOf(301L).equals(n.recipientAccountId())
                                && n.sourceEventKey().startsWith("MERCHANT_REGISTRATION_REVIEW:mer_"))));
        verify(queryMapper, never()).selectReviewerAccountId(any());
    }

    @Test
    void handoverPendingCertificationTodosTransfersLegacyTodosWithAuditAndRejectsNonAdmin() {
        String reviewerAccountRef = "acct_de17a80909bc78690d8ef074a9cfaf7b";
        MerchantTodoHandoverRequestDTO req = new MerchantTodoHandoverRequestDTO();
        req.setTargetReviewerAccountRef(reviewerAccountRef);
        req.setReasonSummary("T133 显式交接历史滞留认证待办");

        assertEquals("FORBIDDEN", assertThrows(BusinessException.class,
                () -> service.handoverPendingCertificationTodos(REVIEWER_PRINCIPAL, req, "idem-h0"))
                .getErrorCode().name());

        when(queryMapper.selectActiveReviewerAccountIdByRef(eq(reviewerAccountRef), any(LocalDateTime.class)))
                .thenReturn(null);
        assertEquals("REVIEWER_NOT_AUTHORIZED", assertThrows(BusinessException.class,
                () -> service.handoverPendingCertificationTodos(ADMIN_PRINCIPAL, req, "idem-h1"))
                .getErrorCode().name());

        when(queryMapper.selectActiveReviewerAccountIdByRef(eq(reviewerAccountRef), any(LocalDateTime.class)))
                .thenReturn(201L);
        TodoItem old1 = new TodoItem();
        old1.setId(228L);
        old1.setTodoRef("todo_11111111111111111111111111111111");
        old1.setAssigneeAccountId(1L);
        old1.setTodoTypeCode("AI_TASK_MANUAL_FOLLOW_UP");
        old1.setSourceEventKey("MERCHANT_CERTIFICATION:AI_TASK_MANUAL_FOLLOW_UP:ai_662ae3fb2394e6d19b8ae4048bbaa2e5");
        old1.setTitle("AI 辅助任务待人工核对");
        old1.setVersion(0L);

        TodoItem old2 = new TodoItem();
        old2.setId(229L);
        old2.setTodoRef("todo_22222222222222222222222222222222");
        old2.setAssigneeAccountId(437L);
        old2.setTodoTypeCode("AI_TASK_MANUAL_FOLLOW_UP");
        old2.setSourceEventKey("MERCHANT_CERTIFICATION:AI_TASK_MANUAL_FOLLOW_UP:ai_662ae3fb2394e6d19b8ae4048bbaa2e5");
        old2.setTitle("Slice 2 duty");
        old2.setVersion(0L);

        when(todoItemMapper.selectLegacyPendingMerchantTodosForUpdate(any(LocalDateTime.class)))
                .thenReturn(List.of(old1, old2));
        when(todoItemMapper.markTransferred(anyLong(), anyLong(), any(LocalDateTime.class))).thenReturn(1);
        when(todoService.createRequired(any())).thenReturn(
                "todo_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                "todo_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");

        var result = service.handoverPendingCertificationTodos(ADMIN_PRINCIPAL, req, "idem-h2");
        assertEquals(2, result.data().transferredCount());
        assertEquals(2, result.data().createdCount());
        verify(todoItemMapper).markTransferred(eq(228L), eq(0L), any(LocalDateTime.class));
        verify(todoItemMapper).markTransferred(eq(229L), eq(0L), any(LocalDateTime.class));
        verify(todoService).createRequired(argThat(cmd ->
                Long.valueOf(201L).equals(cmd.assigneeAccountId())
                        && "MERCHANT_CERTIFICATION:HANDOVER:todo_11111111111111111111111111111111:ai_662ae3fb2394e6d19b8ae4048bbaa2e5"
                        .equals(cmd.sourceEventKey())));
        verify(todoService).createRequired(argThat(cmd ->
                Long.valueOf(201L).equals(cmd.assigneeAccountId())
                        && "MERCHANT_CERTIFICATION:HANDOVER:todo_22222222222222222222222222222222:ai_662ae3fb2394e6d19b8ae4048bbaa2e5"
                        .equals(cmd.sourceEventKey())));
        verify(requiredAuditService, org.mockito.Mockito.times(2)).record(argThat(evt ->
                "TODO_HANDOVER".equals(evt.actionCode())));
        verify(requiredAuditService).record(argThat(evt ->
                "MERCHANT_TODO_HANDOVER_COMPLETED".equals(evt.actionCode())));
    }

    @Test
    void reviewAndRectificationAssignCorrectionTodoAndNoticeToMerchant() {
        MerchantEntity merchant = merchantEntity();
        MerchantCertificationEntity subject = subjectEntity(merchant.getId());
        when(queryMapper.selectMerchantIdByCertRef(SUB_REF)).thenReturn(subject.getMerchantId());
        when(queryMapper.selectMerchantByIdForUpdate(subject.getMerchantId())).thenReturn(merchant);
        when(queryMapper.selectSubjectByRefForUpdate(SUB_REF)).thenReturn(subject);
        when(merchantMapper.selectById(merchant.getId())).thenReturn(merchant);
        when(queryMapper.existsActiveReviewerDuty(201L, SUB_REF)).thenReturn(true);
        when(reviewMapper.insert(any(CertificationReviewEntity.class))).thenReturn(1);
        when(queryMapper.updateSubject(any(), anyLong())).thenReturn(1);
        when(certificationTransitionMapper.insert(any(MerchantCertificationStateTransitionEntity.class))).thenReturn(1);

        CertificationReviewRequestDTO reviewReq = new CertificationReviewRequestDTO();
        reviewReq.setExpectedVersion(1L);
        reviewReq.setConclusionCode("CORRECTION_REQUIRED");
        reviewReq.setReasonSummary("营业执照清晰度不足");
        reviewReq.setCorrectionScope("请重传 MAT-FS-001");
        reviewReq.setRectificationDueAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(3));

        service.reviewCertification(REVIEWER_PRINCIPAL, SUB_REF, reviewReq, "idem-rev");

        verify(todoService).createRequired(argThat(cmd ->
                Long.valueOf(101L).equals(cmd.assigneeAccountId())
                        && "CERTIFICATION_RECTIFICATION".equals(cmd.todoTypeCode())));
        verify(postCommitSupportService).schedule(argThat(evt ->
                evt.notifications().size() == 1
                        && Long.valueOf(101L).equals(evt.notifications().get(0).recipientAccountId())));

        subject.setProcessStatusCode("IN_REVIEW");
        subject.setVersion(2L);
        CertificationRectificationRequestDTO rectReq = new CertificationRectificationRequestDTO();
        rectReq.setExpectedVersion(2L);
        rectReq.setReasonSummary("需要补充签章");
        rectReq.setCorrectionScope("请补充签章原件");
        rectReq.setRectificationDueAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(5));

        service.requestRectification(REVIEWER_PRINCIPAL, SUB_REF, rectReq, "idem-rect");

        verify(todoService).createRequired(argThat(cmd ->
                Long.valueOf(101L).equals(cmd.assigneeAccountId())
                        && "CERTIFICATION_RECTIFICATION".equals(cmd.todoTypeCode())
                        && cmd.sourceEventKey().endsWith(":v3")));
    }

    @Test
    void platformAdminCanReadCertificationStatusWithMaterialsAndFiles() {
        MerchantEntity merchant = merchantEntity();
        MerchantCertificationEntity subject = subjectEntity(merchant.getId());
        when(queryMapper.selectMerchantByRef(MERCHANT_REF)).thenReturn(merchant);
        when(queryMapper.selectCurrentSubject(merchant.getId())).thenReturn(subject);
        when(queryMapper.selectCurrentQualification(merchant.getId())).thenReturn(null);
        MerchantMaterialFileRecord fileRow = new MerchantMaterialFileRecord();
        fileRow.setMaterialRef("mat_0123456789abcdef0123456789abcdef");
        fileRow.setMaterialCode("MAT-FS-001");
        fileRow.setMaterialVersion(1L);
        fileRow.setApplicabilityCode("REQUIRED");
        fileRow.setFileRef(FILE_REF);
        fileRow.setObjectMime("image/png");
        fileRow.setObjectSizeBytes(2048L);
        fileRow.setObjectSha256("a".repeat(64));
        when(queryMapper.selectMaterialFilesBySubject(subject.getId())).thenReturn(List.of(fileRow));

        MerchantCertificationViews.CertificationStatusVO status =
                service.queryCertificationStatus(ADMIN_PRINCIPAL, MERCHANT_REF);

        assertEquals(MERCHANT_REF, status.merchantRef());
        assertEquals(1, status.subject().getMaterials().size());
        assertEquals(FILE_REF, status.subject().getMaterials().get(0).files().get(0).fileRef());
    }

    @Test
    void listMerchantsEnforcesRoleIsolation() {
        MerchantSummaryRecord rec = new MerchantSummaryRecord();
        rec.setMerchantRef(MERCHANT_REF);
        rec.setMerchantTypeCode("FIXED_FOOD_MERCHANT");
        rec.setRegistrationStatusCode("IN_PROGRESS");
        rec.setRegistrationVersion(0L);
        when(queryMapper.listMerchants(any(), any(), any(), any(), any())).thenReturn(List.of(rec));

        MerchantQueryDTO query = new MerchantQueryDTO();
        service.listMerchants(MERCHANT_PRINCIPAL, query);
        service.listMerchants(ADMIN_PRINCIPAL, query);
        service.listMerchants(REVIEWER_PRINCIPAL, query);

        verify(queryMapper).listMerchants(eq(101L), isNull(), isNull(), isNull(), isNull());
        verify(queryMapper, org.mockito.Mockito.times(2)).listMerchants(isNull(), isNull(), isNull(), isNull(), isNull());

        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.listMerchants(ORGANIZER_PRINCIPAL, query));
        assertEquals("FORBIDDEN", forbidden.getErrorCode().name());

        query.setSortBy("BAD_SORT");
        assertEquals("INVALID_QUERY", assertThrows(BusinessException.class,
                () -> service.listMerchants(REVIEWER_PRINCIPAL, query)).getErrorCode().name());
    }

    @Test
    void authorizeCertificationFileEnforcesPermissionMatrixAndRequiredAudit() {
        MerchantEntity merchant = merchantEntity();
        MerchantMaterialFileRecord fileRow = new MerchantMaterialFileRecord();
        fileRow.setMaterialRef("mat_0123456789abcdef0123456789abcdef");
        fileRow.setFileRef(FILE_REF);
        fileRow.setObjectMime("image/png");
        fileRow.setObjectSizeBytes(4096L);
        when(queryMapper.selectMerchantByRef(MERCHANT_REF)).thenReturn(merchant);
        when(queryMapper.selectAuthorizedMaterialFile(merchant.getId(), FILE_REF)).thenReturn(fileRow);

        MerchantCertificationService.MaterialFileAccess access =
                service.authorizeCertificationFile(REVIEWER_PRINCIPAL, MERCHANT_REF, FILE_REF);
        assertEquals(FILE_REF, access.objectRef());
        assertEquals("image/png", access.mime());
        assertEquals(4096L, access.sizeBytes());
        verify(requiredAuditService).record(argThat((AuditEvent evt) ->
                "MERCHANT_CERTIFICATION_MATERIAL_ACCESS_AUTHORIZED".equals(evt.actionCode())
                        && FILE_REF.equals(evt.resultResourceRef())));

        assertEquals("FORBIDDEN_OR_NOT_FOUND", assertThrows(BusinessException.class,
                () -> service.authorizeCertificationFile(OTHER_MERCHANT, MERCHANT_REF, FILE_REF))
                .getErrorCode().name());

        assertEquals("FORBIDDEN", assertThrows(BusinessException.class,
                () -> service.authorizeCertificationFile(ORGANIZER_PRINCIPAL, MERCHANT_REF, FILE_REF))
                .getErrorCode().name());

        doThrow(new RuntimeException("audit down")).when(requiredAuditService).record(any());
        assertEquals("MATERIAL_ACCESS_AUDIT_UNAVAILABLE", assertThrows(BusinessException.class,
                () -> service.authorizeCertificationFile(ADMIN_PRINCIPAL, MERCHANT_REF, FILE_REF))
                .getErrorCode().name());
    }

    @Test
    void ocrPrefillOnboardingReturnsCleanFieldsAndRejectsCrossMerchantFile() {
        FileMetadataEntity ownedFile = new FileMetadataEntity();
        ownedFile.setId(9L);
        ownedFile.setOwnerAccountId(101L);
        ownedFile.setObjectRef(FILE_REF);
        ownedFile.setObjectKey(FILE_REF);
        ownedFile.setObjectSha256("a".repeat(64));
        ownedFile.setLifecycleStatusCode("ACCESSIBLE");
        when(fileMetadataMapper.selectOne(any())).thenReturn(ownedFile);
        when(queryMapper.selectMerchantByAccount(101L)).thenReturn(null);
        String aiJson = "[{\"materialRef\":\"mat_00000000000000000000000000000000\",\"certificateType\":\"BUSINESS_LICENSE\","
                + "\"result\":{\"conclusion\":\"通过\",\"reasons\":[\"通过\"],\"confidence\":0.96,\"rules\":[],"
                + "\"fields\":{\"name\":\"西湖明珠食品商行\",\"document_number\":\"91330100MA20260001\","
                + "\"holder\":\"林清远\",\"address\":\"杭州市西湖区文三路1号\",\"business_scope\":\"预包装食品销售\","
                + "\"valid_from\":\"2024-01-01\",\"valid_until\":null,\"long_term\":true,\"issuing_authority\":\"杭州市西湖区市监局\"}}}]";
        when(certificateAiClient.verify(anyString(), anyString(), any()))
                .thenReturn(new CertificateAiClient.Outcome("PENDING_MANUAL", "PYTHON_AI_SERVICE", aiJson,
                        new BigDecimal("0.96"), "ok", false));

        OnboardingOcrPrefillRequestDTO req = new OnboardingOcrPrefillRequestDTO();
        req.setFileRef(FILE_REF);
        req.setCertificateType("BUSINESS_LICENSE");
        MerchantCertificationViews.OnboardingOcrPrefillVO result = service.ocrPrefillOnboarding(MERCHANT_PRINCIPAL, req);

        assertTrue(result.recognized());
        assertEquals("西湖明珠食品商行", result.prefilledFields().getName());
        assertEquals("91330100MA20260001", result.prefilledFields().getDocumentNumber());
        assertEquals(Boolean.TRUE, result.prefilledFields().getLongTerm());
        verify(requiredAuditService).record(argThat(evt -> "MATERIAL_OCR_PREFILL".equals(evt.actionCode())));

        assertEquals("FILE_SCOPE_DENIED", assertThrows(BusinessException.class,
                () -> service.ocrPrefillOnboarding(OTHER_MERCHANT, req)).getErrorCode().name());
    }

    @Test
    void submitOnboardingRoutesDuplicateIdentityToAdminAndCreatesDualTrackSubmissions() {
        when(queryMapper.selectMerchantByAccountForUpdate(101L)).thenReturn(null);
        when(queryMapper.existsOtherMerchantByIdentityFingerprint(anyString(), isNull())).thenReturn(true);
        when(merchantMapper.insert(any(MerchantEntity.class))).thenAnswer(inv -> {
            MerchantEntity m = inv.getArgument(0);
            m.setId(88L);
            return 1;
        });
        when(certificationMapper.insert(any(MerchantCertificationEntity.class))).thenAnswer(inv -> {
            MerchantCertificationEntity certification = inv.getArgument(0);
            certification.setId("SUBJECT".equals(certification.getCertKindCode()) ? 89L : 90L);
            return 1;
        });
        when(certificationTransitionMapper.insert(any(MerchantCertificationStateTransitionEntity.class))).thenReturn(1);
        when(materialMapper.insert(any(CertificationMaterialEntity.class))).thenAnswer(inv -> {
            CertificationMaterialEntity mat = inv.getArgument(0);
            mat.setId(91L);
            return 1;
        });
        when(structuredFieldMapper.insert(any(MaterialStructuredFieldEntity.class))).thenReturn(1);
        when(queryMapper.selectPlatformAdminAccountId(any())).thenReturn(301L);
        when(queryMapper.selectReviewerAccountId(any())).thenReturn(201L);

        CertificationMaterialRequestDTO subMat = new CertificationMaterialRequestDTO();
        subMat.setMaterialCode("MAT-FS-001");
        subMat.setFileRefs(List.of(FILE_REF));
        subMat.setStructuredFields(Map.of("FS_NAME_SUMMARY", "重复主体测试店"));

        CertificationMaterialRequestDTO qualFile = new CertificationMaterialRequestDTO();
        qualFile.setMaterialCode("MAT-FQ-001");
        qualFile.setFileRefs(List.of(FILE_REF));
        qualFile.setStructuredFields(Map.of("FQ_FOOD_LICENSE_SUMMARY", "JY13301000001"));

        CertificationMaterialRequestDTO qualMin = new CertificationMaterialRequestDTO();
        qualMin.setMaterialCode("MAT-FQ-004");
        qualMin.setStructuredFields(Map.of("FQ_MINIMUM_QUALIFICATION_SUMMARY", "预包装食品及热食制售"));

        MerchantOnboardingSubmitRequestDTO req = new MerchantOnboardingSubmitRequestDTO();
        req.setMerchantTypeCode("FIXED_FOOD_MERCHANT");
        req.setIdentitySummary("重复主体测试店");
        req.setIdentityValue("91330100DUP0001");
        req.setAgencyProofRequired(false);
        req.setSubjectMaterials(List.of(subMat));
        req.setQualificationMaterials(List.of(qualFile, qualMin));

        var result = service.submitOnboarding(MERCHANT_PRINCIPAL, req, "idem-onboard-dup");

        assertTrue(result.data().duplicateIdentityDetected());
        assertEquals("IDENTITY_OWNERSHIP_DISPUTED", result.data().registrationStatusCode());
        verify(todoService).createRequired(argThat(cmd ->
                Long.valueOf(301L).equals(cmd.assigneeAccountId())
                        && "MERCHANT_REGISTRATION_GOVERNANCE".equals(cmd.todoTypeCode())));
        verify(todoService).createRequired(argThat(cmd ->
                Long.valueOf(201L).equals(cmd.assigneeAccountId())
                        && "SUBJECT_CERTIFICATION_REVIEW".equals(cmd.todoTypeCode())));
        verify(todoService).createRequired(argThat(cmd ->
                Long.valueOf(201L).equals(cmd.assigneeAccountId())
                        && "QUALIFICATION_CERTIFICATION_REVIEW".equals(cmd.todoTypeCode())));
    }

    @Test
    void decideWorkbenchAllowsIndependentDualOutcomesAndBlocksAdminAndInvalidLinkage() {
        MerchantEntity merchant = merchantEntity();
        merchant.setRegistrationStatusCode("IN_PROGRESS");
        merchant.setRegistrationIdentityFingerprint("f".repeat(64));
        MerchantCertificationEntity subject = subjectEntity(merchant.getId());
        MerchantCertificationEntity qual = qualificationEntity(merchant.getId());
        when(queryMapper.selectMerchantByRefForUpdate(MERCHANT_REF)).thenReturn(merchant);
        when(queryMapper.selectCurrentSubjectForUpdate(merchant.getId())).thenReturn(subject);
        when(queryMapper.selectCurrentQualificationForUpdate(merchant.getId())).thenReturn(qual);
        when(queryMapper.selectCurrentSubject(merchant.getId())).thenReturn(subject);
        when(queryMapper.selectCurrentQualification(merchant.getId())).thenReturn(qual);
        when(merchantMapper.selectById(merchant.getId())).thenReturn(merchant);
        when(queryMapper.existsOtherMerchantByIdentityFingerprint(anyString(), eq(merchant.getId()))).thenReturn(false);
        when(queryMapper.existsActiveReviewerDuty(201L, SUB_REF)).thenReturn(true);
        when(queryMapper.existsActiveReviewerDuty(201L, qual.getCertificationRef())).thenReturn(true);
        when(queryMapper.updateMerchant(any(), anyLong())).thenReturn(1);
        when(reviewMapper.insert(any(CertificationReviewEntity.class))).thenReturn(1);
        when(queryMapper.updateSubject(any(), anyLong())).thenReturn(1);
        when(queryMapper.updateQualification(any(), anyLong())).thenReturn(1);
        when(certificationTransitionMapper.insert(any(MerchantCertificationStateTransitionEntity.class))).thenReturn(1);

        WorkbenchReviewDecisionRequestDTO.StageDecisionDTO subApprove = new WorkbenchReviewDecisionRequestDTO.StageDecisionDTO();
        subApprove.setExpectedVersion(1L);
        subApprove.setConclusionCode("APPROVED");
        subApprove.setReasonSummary("主体营业执照核验通过");

        WorkbenchReviewDecisionRequestDTO.StageDecisionDTO qualCorrection = new WorkbenchReviewDecisionRequestDTO.StageDecisionDTO();
        qualCorrection.setExpectedVersion(1L);
        qualCorrection.setConclusionCode("CORRECTION_REQUIRED");
        qualCorrection.setReasonSummary("食品经营许可证照片反光模糊");
        qualCorrection.setCorrectionScope("请重新拍摄清晰食品经营许可证原件");
        qualCorrection.setRectificationDueAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(3));

        WorkbenchReviewDecisionRequestDTO req = new WorkbenchReviewDecisionRequestDTO();
        req.setSubjectDecision(subApprove);
        req.setQualificationDecision(qualCorrection);

        assertEquals("FORBIDDEN", assertThrows(BusinessException.class,
                () -> service.decideWorkbench(ADMIN_PRINCIPAL, MERCHANT_REF, req, "idem-wb-admin"))
                .getErrorCode().name());

        var result = service.decideWorkbench(REVIEWER_PRINCIPAL, MERCHANT_REF, req, "idem-wb-mixed");

        assertEquals("REGISTRATION_COMPLETED", result.data().registrationStatusCode());
        assertEquals("APPROVED_VALID", subject.getCurrentEffectStatusCode());
        assertEquals("CLOSED", subject.getProcessStatusCode());
        assertEquals("NOT_SUBMITTED", qual.getCurrentEffectStatusCode());
        assertEquals("CORRECTION_REQUIRED", qual.getProcessStatusCode());

        // 单向联动守卫：主体未生效时，绝不允许经营资质批准通过
        MerchantCertificationEntity unapprovedSubject = subjectEntity(merchant.getId());
        unapprovedSubject.setCurrentEffectStatusCode("NOT_SUBMITTED");
        MerchantCertificationEntity pendingQual = qualificationEntity(merchant.getId());
        when(queryMapper.selectCurrentSubjectForUpdate(merchant.getId())).thenReturn(unapprovedSubject);
        when(queryMapper.selectCurrentQualificationForUpdate(merchant.getId())).thenReturn(pendingQual);

        WorkbenchReviewDecisionRequestDTO.StageDecisionDTO qualApprove = new WorkbenchReviewDecisionRequestDTO.StageDecisionDTO();
        qualApprove.setExpectedVersion(1L);
        qualApprove.setConclusionCode("APPROVED");
        qualApprove.setReasonSummary("尝试越过主体直接批准资质");
        WorkbenchReviewDecisionRequestDTO invalidReq = new WorkbenchReviewDecisionRequestDTO();
        invalidReq.setQualificationDecision(qualApprove);

        assertEquals("SUBJECT_CERT_NOT_EFFECTIVE", assertThrows(BusinessException.class,
                () -> service.decideWorkbench(REVIEWER_PRINCIPAL, MERCHANT_REF, invalidReq, "idem-wb-block"))
                .getErrorCode().name());
    }

    @Test
    void assignWorkbenchAndReportDisputeEnforceRolesAndAudit() {
        MerchantEntity merchant = merchantEntity();
        merchant.setRegistrationStatusCode("IN_PROGRESS");
        MerchantCertificationEntity subject = subjectEntity(merchant.getId());
        when(queryMapper.selectMerchantByRefForUpdate(MERCHANT_REF)).thenReturn(merchant);
        when(queryMapper.selectCurrentSubjectForUpdate(merchant.getId())).thenReturn(subject);
        when(queryMapper.selectCurrentQualificationForUpdate(merchant.getId())).thenReturn(null);
        ActiveReviewerRecord revRec = new ActiveReviewerRecord();
        revRec.setAccountId(201L);
        revRec.setAccountRef("acct_rev");
        revRec.setLoginIdentifier("reviewer");
        when(queryMapper.selectActiveReviewerByAccountId(eq(201L), any())).thenReturn(revRec);
        TodoItem oldTodo = new TodoItem();
        oldTodo.setId(501L);
        oldTodo.setTodoRef("todo_11111111111111111111111111111111");
        oldTodo.setAssigneeAccountId(999L);
        oldTodo.setTodoTypeCode("SUBJECT_CERTIFICATION_REVIEW");
        oldTodo.setSourceEventKey("MERCHANT_CERTIFICATION:SUBJECT_CERTIFICATION_REVIEW:" + SUB_REF);
        oldTodo.setTitle("主体认证待审核");
        oldTodo.setVersion(0L);
        when(todoItemMapper.selectPendingMerchantTodosByRefsForUpdate(any())).thenReturn(List.of(oldTodo));
        when(todoItemMapper.markTransferred(eq(501L), eq(0L), any())).thenReturn(1);
        when(todoService.createRequired(any())).thenReturn("todo_22222222222222222222222222222222");

        WorkbenchAssignRequestDTO assignReq = new WorkbenchAssignRequestDTO();
        assignReq.setReasonSummary("认领待审任务");
        var assigned = service.assignWorkbench(REVIEWER_PRINCIPAL, MERCHANT_REF, assignReq, "idem-claim");
        assertEquals(1, assigned.data().transferredCount());
        assertEquals("reviewer", assigned.data().assignedReviewerLogin());

        assertEquals("FORBIDDEN", assertThrows(BusinessException.class,
                () -> service.assignWorkbench(MERCHANT_PRINCIPAL, MERCHANT_REF, assignReq, "idem-claim-forbid"))
                .getErrorCode().name());

        when(queryMapper.updateMerchant(any(), eq(1L))).thenReturn(1);
        when(queryMapper.selectPlatformAdminAccountId(any())).thenReturn(301L);
        WorkbenchReportDisputeRequestDTO disputeReq = new WorkbenchReportDisputeRequestDTO();
        disputeReq.setExpectedVersion(1L);
        disputeReq.setDisputeKind("OWNERSHIP_DISPUTE");
        disputeReq.setReasonSummary("疑似冒用他人营业执照");
        var disputed = service.reportWorkbenchDispute(REVIEWER_PRINCIPAL, MERCHANT_REF, disputeReq, "idem-dispute");
        assertEquals("IDENTITY_OWNERSHIP_DISPUTED", disputed.data().getRegistrationStatusCode());
        verify(todoService).createRequired(argThat(cmd ->
                Long.valueOf(301L).equals(cmd.assigneeAccountId())
                        && "MERCHANT_REGISTRATION_GOVERNANCE".equals(cmd.todoTypeCode())));
    }

    @Test
    void getReviewWorkbenchHighlightsFieldDiscrepanciesAndBlocksMerchant() {
        MerchantEntity merchant = merchantEntity();
        merchant.setRegistrationIdentitySummary("西湖小吃店");
        merchant.setRegistrationIdentityFingerprint("a".repeat(64));
        MerchantCertificationEntity subject = subjectEntity(merchant.getId());
        when(queryMapper.selectMerchantByRef(MERCHANT_REF)).thenReturn(merchant);
        when(queryMapper.selectCurrentSubject(merchant.getId())).thenReturn(subject);
        when(queryMapper.selectCurrentQualification(merchant.getId())).thenReturn(null);
        MerchantMaterialFileRecord fileRow = new MerchantMaterialFileRecord();
        fileRow.setMaterialId(701L);
        fileRow.setMaterialRef("mat_0123456789abcdef0123456789abcdef");
        fileRow.setMaterialCode("MAT-FS-001");
        fileRow.setMaterialVersion(1L);
        fileRow.setApplicabilityCode("REQUIRED");
        fileRow.setFileRef(FILE_REF);
        fileRow.setObjectMime("image/png");
        fileRow.setObjectSizeBytes(2048L);
        fileRow.setObjectSha256("a".repeat(64));
        when(queryMapper.selectMaterialFilesBySubject(subject.getId())).thenReturn(List.of(fileRow));
        MaterialStructuredFieldEntity sfName = new MaterialStructuredFieldEntity();
        sfName.setMerchantMaterialId(701L);
        sfName.setFieldCode("FS_NAME_SUMMARY");
        sfName.setFieldValueSummary("商户手填店名");
        when(structuredFieldMapper.selectList(any())).thenReturn(List.of(sfName));

        AiProcessingTaskEntity task = new AiProcessingTaskEntity();
        task.setId(801L);
        task.setTaskRef("ai_0123456789abcdef0123456789abcdef");
        task.setCertificationId(subject.getId());
        task.setTaskTypeCode("RULE_ASSISTANCE");
        task.setTaskStatusCode("PENDING_MANUAL");
        task.setVersion(1L);
        when(aiTaskMapper.selectList(any())).thenReturn(List.of(task));
        when(certificationMapper.selectById(subject.getId())).thenReturn(subject);
        AiAssistanceResultEntity aiRes = new AiAssistanceResultEntity();
        aiRes.setAiProcessingTaskId(801L);
        aiRes.setProviderCode("PYTHON_AI_SERVICE");
        aiRes.setCandidateResultJson("{\"name\":\"营业执照识别真名\",\"document_number\":\"91330100REAL\"}");
        aiRes.setConfidence(new BigDecimal("0.93"));
        aiRes.setUnverified(true);
        aiRes.setUnofficialSimulation(false);
        when(aiResultMapper.selectList(any())).thenReturn(List.of(aiRes));
        when(queryMapper.listActiveReviewers(any())).thenReturn(List.of());

        assertEquals("FORBIDDEN", assertThrows(BusinessException.class,
                () -> service.getReviewWorkbench(MERCHANT_PRINCIPAL, MERCHANT_REF)).getErrorCode().name());

        var wb = service.getReviewWorkbench(REVIEWER_PRINCIPAL, MERCHANT_REF);
        assertEquals(1, wb.aiTasks().size());
        assertFalse(wb.commonRejectionReasons().isEmpty());
        var nameDiff = wb.fieldComparisons().stream().filter(c -> "name".equals(c.fieldKey())).findFirst().orElse(null);
        assertNotNull(nameDiff);
        assertEquals("MISMATCH", nameDiff.matchStatus());
        assertEquals("商户手填店名", nameDiff.merchantValue());
        assertEquals("营业执照识别真名", nameDiff.aiValue());
    }

    @Test
    void documentNumberComparisonUsesStrictEqualityAcrossQualificationAndSubject() {
        assertDocumentNumberComparison("QUALIFICATION", "JY133021200012349", "JY13302120001234", "MISMATCH");
        assertDocumentNumberComparison("QUALIFICATION", "JY1330212000123", "JY13302120001234", "MISMATCH");
        assertDocumentNumberComparison("QUALIFICATION", "JY13302120091234", "JY13302120001234", "MISMATCH");
        assertDocumentNumberComparison("QUALIFICATION", "JY13302120001234", "JY13302120001234", "MATCH");

        assertDocumentNumberComparison("SUBJECT", "91330100MA202600019", "91330100MA20260001", "MISMATCH");
        assertDocumentNumberComparison("SUBJECT", "91330100MA2026000", "91330100MA20260001", "MISMATCH");
        assertDocumentNumberComparison("SUBJECT", "91330100MB20260001", "91330100MA20260001", "MISMATCH");
        assertDocumentNumberComparison("SUBJECT", "91330100MA20260001", "91330100MA20260001", "MATCH");
    }

    private void assertDocumentNumberComparison(String stage, String merchantNumber,
                                                String aiNumber, String expectedMatchStatus) {
        MerchantEntity merchant = merchantEntity();
        merchant.setRegistrationIdentitySummary("宁波市示例餐饮管理有限公司");
        merchant.setRegistrationIdentityFingerprint("a".repeat(64));
        MerchantCertificationEntity subject = "SUBJECT".equals(stage) ? subjectEntity(merchant.getId()) : null;
        MerchantCertificationEntity qual = "QUALIFICATION".equals(stage) ? qualificationEntity(merchant.getId()) : null;
        when(queryMapper.selectMerchantByRef(MERCHANT_REF)).thenReturn(merchant);
        when(queryMapper.selectCurrentSubject(merchant.getId())).thenReturn(subject);
        when(queryMapper.selectCurrentQualification(merchant.getId())).thenReturn(qual);
        when(queryMapper.listActiveReviewers(any())).thenReturn(List.of());

        MerchantMaterialFileRecord fileRow = new MerchantMaterialFileRecord();
        fileRow.setMaterialId("SUBJECT".equals(stage) ? 711L : 712L);
        fileRow.setMaterialRef("mat_0123456789abcdef0123456789abcdef");
        fileRow.setMaterialCode("SUBJECT".equals(stage) ? "MAT-FS-001" : "MAT-FQ-001");
        fileRow.setMaterialVersion(1L);
        fileRow.setApplicabilityCode("REQUIRED");
        fileRow.setFileRef(FILE_REF);
        fileRow.setObjectMime("image/png");
        fileRow.setObjectSizeBytes(2048L);
        fileRow.setObjectSha256("a".repeat(64));
        if ("SUBJECT".equals(stage)) {
            when(queryMapper.selectMaterialFilesBySubject(subject.getId())).thenReturn(List.of(fileRow));
        } else {
            when(queryMapper.selectMaterialFilesByQualification(qual.getId())).thenReturn(List.of(fileRow));
        }

        MaterialStructuredFieldEntity numField = new MaterialStructuredFieldEntity();
        numField.setMerchantMaterialId(fileRow.getMaterialId());
        numField.setFieldCode("SUBJECT".equals(stage) ? "FS_IDENTITY_CODE_SUMMARY" : "FQ_LICENSE_NUMBER_SUMMARY");
        numField.setFieldValueSummary(merchantNumber);
        when(structuredFieldMapper.selectList(any())).thenReturn(List.of(numField));

        AiProcessingTaskEntity task = new AiProcessingTaskEntity();
        task.setId("SUBJECT".equals(stage) ? 811L : 812L);
        task.setTaskRef("ai_1123456789abcdef0123456789abcdef");
        if ("SUBJECT".equals(stage)) {
            task.setCertificationId(subject.getId());
            when(certificationMapper.selectById(subject.getId())).thenReturn(subject);
        } else {
            task.setCertificationId(qual.getId());
            when(certificationMapper.selectById(qual.getId())).thenReturn(qual);
        }
        task.setTaskTypeCode("RULE_ASSISTANCE");
        task.setTaskStatusCode("PENDING_MANUAL");
        task.setVersion(1L);
        when(aiTaskMapper.selectList(any())).thenReturn(List.of(task));

        AiAssistanceResultEntity aiRes = new AiAssistanceResultEntity();
        aiRes.setAiProcessingTaskId(task.getId());
        aiRes.setProviderCode("PYTHON_AI_SERVICE");
        aiRes.setCandidateResultJson("{\"document_number\":\"" + aiNumber + "\"}");
        aiRes.setConfidence(new BigDecimal("0.96"));
        aiRes.setUnverified(true);
        aiRes.setUnofficialSimulation(false);
        when(aiResultMapper.selectList(any())).thenReturn(List.of(aiRes));

        var wb = service.getReviewWorkbench(REVIEWER_PRINCIPAL, MERCHANT_REF);
        var docRow = wb.fieldComparisons().stream()
                .filter(c -> stage.equals(c.stage()) && "document_number".equals(c.fieldKey()))
                .findFirst().orElse(null);
        assertNotNull(docRow);
        assertEquals(merchantNumber, docRow.merchantValue());
        assertEquals(aiNumber, docRow.aiValue());
        assertEquals(expectedMatchStatus, docRow.matchStatus());
    }

    @Test
    void certificationBasisKeepsSubjectAndQualificationValidityIndependent() {
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(
                        new com.baomidou.mybatisplus.core.MybatisConfiguration(), "certification-basis"),
                MerchantCertificationEntity.class);
        MerchantEntity merchant = merchantEntity();
        MerchantCertificationEntity subject = subjectEntity(merchant.getId());
        MerchantCertificationEntity qualification = qualificationEntity(merchant.getId());
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        for (MerchantCertificationEntity item : List.of(subject, qualification)) {
            item.setDecisionCode("APPROVED");
            item.setCurrentEffectStatusCode("APPROVED_VALID");
            item.setEffectiveAt(now.minusDays(10));
        }
        subject.setExpiresAt(now.plusDays(10));
        qualification.setExpiresAt(now.minusDays(1));
        when(queryMapper.selectMerchantByRef(MERCHANT_REF)).thenReturn(merchant);
        when(queryMapper.selectCurrentSubject(merchant.getId())).thenReturn(subject);
        when(queryMapper.selectCurrentQualification(merchant.getId())).thenReturn(qualification);
        when(certificationMapper.selectOne(any())).thenAnswer(invocation -> {
            com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MerchantCertificationEntity> query =
                    invocation.getArgument(0);
            query.getSqlSegment();
            if (query.getParamNameValuePairs().containsValue("SUBJECT")) return subject;
            assertTrue(query.getParamNameValuePairs().containsValue("QUALIFICATION"));
            return qualification;
        });

        var status = service.queryCertificationStatus(MERCHANT_PRINCIPAL, MERCHANT_REF);

        assertTrue(status.subjectUsable());
        assertFalse(status.qualificationUsable());
    }

    private MerchantCertificationEntity qualificationEntity(Long merchantId) {
        MerchantCertificationEntity qual = new MerchantCertificationEntity("QUALIFICATION");
        qual.setId(78L);
        qual.setCertificationRef("qcert_0123456789abcdef0123456789abcdef");
        qual.setMerchantId(merchantId);
        qual.setCertificationVersion(1L);
        qual.setCurrentMarker(true);
        qual.setCurrentEffectStatusCode("NOT_SUBMITTED");
        qual.setProcessKindCode("FIRST");
        qual.setProcessStatusCode("IN_REVIEW");
        qual.setSubjectApplicabilityGateCode("CLEAR");
        qual.setVersion(1L);
        return qual;
    }

    private MerchantEntity merchantEntity() {
        MerchantEntity merchant = new MerchantEntity();
        merchant.setId(55L);
        merchant.setMerchantRef(MERCHANT_REF);
        merchant.setAccountId(101L);
        merchant.setMerchantTypeCode("FIXED_FOOD_MERCHANT");
        merchant.setRegistrationStatusCode("REGISTRATION_COMPLETED");
        merchant.setVersion(1L);
        return merchant;
    }

    private MerchantCertificationEntity subjectEntity(Long merchantId) {
        MerchantCertificationEntity subject = new MerchantCertificationEntity("SUBJECT");
        subject.setId(77L);
        subject.setCertificationRef(SUB_REF);
        subject.setMerchantId(merchantId);
        subject.setCertificationVersion(1L);
        subject.setCurrentMarker(true);
        subject.setCurrentEffectStatusCode("NOT_SUBMITTED");
        subject.setProcessKindCode("FIRST");
        subject.setProcessStatusCode("IN_REVIEW");
        subject.setVersion(1L);
        return subject;
    }
}
