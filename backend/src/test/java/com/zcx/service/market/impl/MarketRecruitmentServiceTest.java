package com.zcx.service.market.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.exception.ErrorCode;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.market.CategoryQuotaRequest;
import com.zcx.domain.dto.market.CreateMarketRequest;
import com.zcx.domain.dto.market.MarketApplicationPolicyRequest;
import com.zcx.domain.dto.market.RecruitmentMarketQueryDTO;
import com.zcx.domain.entity.admission.AdmissionRecords;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.market.MarketApplicationPolicy;
import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerCertificationCurrent;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.mapper.admission.ActivityAdmissionMapper;
import com.zcx.mapper.audit.AuditLogMapper;
import com.zcx.mapper.market.ActivityReviewerAssignmentMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.market.MarketApplicationPolicyMapper;
import com.zcx.mapper.market.MarketLifecycleHistoryMapper;
import com.zcx.mapper.market.MarketPublicationHistoryMapper;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.mapper.organization.OrganizerCertificationCurrentMapper;
import com.zcx.mapper.organization.OrganizerMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.admission.ActivityAdmissionService;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/** P-03 招商招摊字段校验、剩余名额口径、在招列表与受邀定向落地页单测。 */
@ExtendWith(MockitoExtension.class)
class MarketRecruitmentServiceTest {

    @Mock private ScopeGuard scopeGuard;
    @Mock private FoodMarketMapper foodMarketMapper;
    @Mock private MarketApplicationPolicyMapper policyMapper;
    @Mock private MarketLifecycleHistoryMapper lifecycleHistoryMapper;
    @Mock private MarketPublicationHistoryMapper publicationHistoryMapper;
    @Mock private ActivityReviewerAssignmentMapper reviewerAssignmentMapper;
    @Mock private OrganizerCertificationCurrentMapper certificationCurrentMapper;
    @Mock private IdempotencyGuard idempotencyGuard;
    @Mock private RequiredAuditService requiredAuditService;
    @Mock private AuditLogMapper auditLogMapper;
    @Mock private TodoService todoService;
    @Mock private PostCommitSupportService postCommitSupportService;
    @Mock private ActivityAdmissionService admissionService;
    @Mock private OrganizerMapper organizerMapper;
    @Mock private ActivityAdmissionMapper admissionMapper;
    @Mock private MerchantCertificationQueryMapper merchantQueryMapper;

    private MarketLifecycleServiceImpl lifecycleService;
    private MarketRecruitmentServiceImpl recruitmentService;

    private static final SecurityPrincipal ORG_ADMIN =
            new SecurityPrincipal(101L, "acct_11111111111111111111111111111111", "fam_1");
    private static final SecurityPrincipal MERCHANT =
            new SecurityPrincipal(202L, "acct_22222222222222222222222222222222", "fam_2");

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        ExternalRefGenerator refGenerator = new ExternalRefGenerator();
        lifecycleService = new MarketLifecycleServiceImpl(
                scopeGuard, foodMarketMapper, policyMapper, lifecycleHistoryMapper, publicationHistoryMapper,
                reviewerAssignmentMapper, certificationCurrentMapper, idempotencyGuard, requiredAuditService,
                auditLogMapper, todoService, postCommitSupportService, refGenerator, objectMapper, admissionService);
        recruitmentService = new MarketRecruitmentServiceImpl(
                scopeGuard, foodMarketMapper, organizerMapper, policyMapper, admissionMapper,
                merchantQueryMapper, lifecycleService, idempotencyGuard, requiredAuditService,
                refGenerator, objectMapper);
    }

    @Test
    void createMarketValidatesRecruitmentQuotasAndGeneratesInviteToken() {
        Organizer organizer = new Organizer();
        organizer.setId(11L);
        organizer.setOrganizerRef("org_11111111111111111111111111111111");
        organizer.setDisplayName("金东测试主办方有限公司");
        OrganizerMemberRecord memberRecord = new OrganizerMemberRecord();
        memberRecord.setId(21L);
        memberRecord.setOrganizerId(11L);
        memberRecord.setOrganizerRef(organizer.getOrganizerRef());
        OrganizerMember member = new OrganizerMember();
        member.setId(21L);
        member.setOrganizerId(11L);
        OrganizerCertificationCurrent cert = new OrganizerCertificationCurrent();
        cert.setCurrentEffectStatus("APPROVED_VALID");

        ScopeGuard.RoleContext orgRoleCtx = new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of(memberRecord));
        when(scopeGuard.resolveRole(ORG_ADMIN.accountId())).thenReturn(orgRoleCtx);
        when(scopeGuard.requireOrganizerAdmin(ORG_ADMIN, organizer.getOrganizerRef()))
                .thenReturn(new ScopeGuard.OrganizerScope(orgRoleCtx, organizer, member));
        when(scopeGuard.resolveApprovedRole(ORG_ADMIN.accountId())).thenReturn(orgRoleCtx);
        when(certificationCurrentMapper.selectByOrganizerRefForUpdate(organizer.getOrganizerRef())).thenReturn(cert);
        when(idempotencyGuard.begin(anyString(), anyString(), any()))
                .thenReturn(new IdempotencyGuard.Decision("MARKET_CREATE", "k".repeat(64), "f".repeat(64), false, null));

        // 1) 品类配额总和超出摊位总数 -> 400
        CreateMarketRequest invalidReq = baseCreateRequest();
        invalidReq.setTotalBoothSlots(10);
        CategoryQuotaRequest q1 = new CategoryQuotaRequest();
        q1.setCategoryName("饮品");
        q1.setQuotaCount(6);
        CategoryQuotaRequest q2 = new CategoryQuotaRequest();
        q2.setCategoryName("烧烤");
        q2.setQuotaCount(5);
        invalidReq.setCategoryQuotas(List.of(q1, q2));
        BusinessException quotaEx = assertThrows(BusinessException.class,
                () -> lifecycleService.create(ORG_ADMIN, invalidReq, "idem-bad-quota"));
        assertEquals(ErrorCode.VALIDATION_FAILED, quotaEx.getErrorCode());

        // 2) 合法招商参数创建成功并生成 minv_ 令牌与剩余名额口径
        CreateMarketRequest validReq = baseCreateRequest();
        validReq.setFeeSummary("摊位费 300 元/天，卫生押金 500 元活动后无异常全退（线下结算）");
        validReq.setOperatingConditions("提供 220V 电源，禁止使用液化气明火");
        validReq.setApplicationOpenAt(LocalDateTime.of(2026, 12, 8, 0, 0));
        validReq.setApplicationDeadlineAt(LocalDateTime.of(2026, 12, 18, 23, 59));
        validReq.setResultExpectedSummary("提交后 2 个工作日内完成复核并站内通知");
        validReq.setTotalBoothSlots(20);
        CategoryQuotaRequest drink = new CategoryQuotaRequest();
        drink.setCategoryName("饮品甜点");
        drink.setQuotaCount(8);
        validReq.setCategoryQuotas(List.of(drink));
        validReq.setAllowedMerchantTypes(List.of("FIXED_FOOD_MERCHANT", "FOOD_STALL"));
        validReq.setRecruitmentMode("INVITE_ONLY");

        when(foodMarketMapper.insertSlice1(any())).thenAnswer(inv -> {
            FoodMarket m = inv.getArgument(0);
            m.setId(501L);
            return 1;
        });
        when(policyMapper.insert(any())).thenReturn(1);
        AuditLog audit = new AuditLog();
        audit.setAuditRef("aud_11111111111111111111111111111111");
        when(auditLogMapper.selectRecentIdempotency(anyString(), anyString(), any())).thenReturn(audit);
        when(lifecycleHistoryMapper.insert(any())).thenReturn(1);
        when(foodMarketMapper.countCurrentApproved(501L)).thenReturn(3);
        when(foodMarketMapper.countCurrentAllocated(501L)).thenReturn(2);

        MarketViews.Market created = lifecycleService.create(ORG_ADMIN, validReq, "idem-good-market").data();
        assertNotNull(created.recruitment());
        assertEquals("INVITE_ONLY", created.recruitment().recruitmentMode());
        assertTrue(created.recruitment().inviteToken().startsWith("minv_"));
        assertEquals(20, created.recruitment().totalBoothSlots());
        assertEquals(3, created.recruitment().approvedCount());
        assertEquals(17, created.recruitment().remainingSlots());
        assertTrue(created.recruitment().slotMeaningNotice().contains("不代表保证录用"));
        assertEquals(1, created.recruitment().categoryQuotas().size());
    }

    @Test
    void inviteLandingReturnsFourQuestionsAndListRequiresMerchantRole() {
        FoodMarket market = new FoodMarket();
        market.setId(601L);
        market.setMarketRef("mkt_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
        market.setOrganizerId(11L);
        market.setDisplayName("金东冬日美食夜集");
        market.setCategoryCode("FOOD_MARKET");
        market.setRegionCode("JINHUA_JINDONG");
        market.setVenueSummary("金华市金东区多湖广场");
        market.setPlannedStartAt(LocalDateTime.of(2026, 12, 20, 10, 0));
        market.setPlannedEndAt(LocalDateTime.of(2026, 12, 22, 22, 0));
        market.setLifecycleStatus("CREATED_NOT_OPEN");
        market.setApplicationStatus("OPEN");
        market.setRecruitmentFeeSummary("摊位费 200 元/天");
        market.setRecruitmentOperatingConditions("仅限预包装与轻食，不提供明火");
        market.setRecruitmentResultExpectedSummary("报名截止后 24 小时内站内公布结果");
        market.setRecruitmentTotalBoothSlots(15);
        market.setRecruitmentCategoryQuotasJson("[{\"categoryName\":\"轻食烘焙\",\"quotaCount\":6}]");
        market.setRecruitmentAllowedMerchantTypesJson("[\"FIXED_FOOD_MERCHANT\"]");
        market.setRecruitmentMode("INVITE_ONLY");
        market.setRecruitmentInviteToken("minv_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");

        Organizer org = new Organizer();
        org.setId(11L);
        org.setOrganizerRef("org_11111111111111111111111111111111");
        org.setDisplayName("金东文旅市集运营有限公司");
        MarketApplicationPolicy policy = new MarketApplicationPolicy();
        policy.setConditionCodes("[\"NO_OPEN_FLAME\"]");
        policy.setMaterialCategoryCodes("[\"MAT-ACT-006\"]");
        MerchantEntity merchantEntity = new MerchantEntity();
        merchantEntity.setId(77L);
        AdmissionRecords.Application existing = new AdmissionRecords.Application();
        existing.setApplicationRef("app_cccccccccccccccccccccccccccccccc");
        existing.setStatusCode("DRAFT");

        when(foodMarketMapper.selectByInviteToken("minv_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb")).thenReturn(market);
        when(organizerMapper.selectById(11L)).thenReturn(org);
        when(policyMapper.selectByMarketRef(market.getMarketRef())).thenReturn(policy);
        when(foodMarketMapper.countCurrentApproved(601L)).thenReturn(4);
        when(foodMarketMapper.countCurrentAllocated(601L)).thenReturn(2);
        when(scopeGuard.resolveApprovedRole(MERCHANT.accountId()))
                .thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        when(merchantQueryMapper.selectMerchantByAccount(MERCHANT.accountId())).thenReturn(merchantEntity);
        when(admissionMapper.selectCurrent(601L, 77L)).thenReturn(existing);

        MarketViews.RecruitmentMarket landing = recruitmentService.getByInviteToken(
                MERCHANT, "minv_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        assertEquals("金东文旅市集运营有限公司", landing.organizerDisplayName());
        assertEquals("摊位费 200 元/天", landing.feeSummary());
        assertEquals("仅限预包装与轻食，不提供明火", landing.operatingConditions());
        assertEquals("报名截止后 24 小时内站内公布结果", landing.resultExpectedSummary());
        assertEquals(11, landing.remainingSlots());
        assertEquals("app_cccccccccccccccccccccccccccccccc", landing.existingApplicationRef());
        assertTrue(landing.slotMeaningNotice().contains("不代表保证录用"));

        // 无效令牌返回 404
        when(foodMarketMapper.selectByInviteToken("minv_00000000000000000000000000000000")).thenReturn(null);
        BusinessException nf = assertThrows(BusinessException.class,
                () -> recruitmentService.getByInviteToken(null, "minv_00000000000000000000000000000000"));
        assertEquals(ErrorCode.FORBIDDEN_OR_NOT_FOUND, nf.getErrorCode());

        // 非商户角色调用在招大厅返回 403
        when(scopeGuard.resolveApprovedRole(ORG_ADMIN.accountId()))
                .thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of()));
        BusinessException fb = assertThrows(BusinessException.class,
                () -> recruitmentService.listRecruitingMarkets(ORG_ADMIN, new RecruitmentMarketQueryDTO()));
        assertEquals(ErrorCode.FORBIDDEN, fb.getErrorCode());
    }

    private CreateMarketRequest baseCreateRequest() {
        CreateMarketRequest req = new CreateMarketRequest();
        req.setDisplayName("测试美食市集");
        req.setCategoryCode("FOOD_MARKET");
        req.setRegionCode("JINHUA_JINDONG");
        req.setVenueSummary("金华市金东区示例广场");
        req.setPlannedStartAt(LocalDateTime.of(2026, 12, 20, 10, 0));
        req.setPlannedEndAt(LocalDateTime.of(2026, 12, 22, 22, 0));
        MarketApplicationPolicyRequest policy = new MarketApplicationPolicyRequest();
        policy.setConditionCodes(List.of());
        policy.setMaterialCategoryCodes(List.of());
        req.setApplicationPolicy(policy);
        return req;
    }
}
