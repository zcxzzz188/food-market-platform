package com.zcx.service.closeout.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.exception.ErrorCode;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.closeout.CloseoutRequests;
import com.zcx.domain.entity.admission.AdmissionRecords;
import com.zcx.domain.entity.closeout.CloseoutRecords;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.onsite.OnsiteRecords;
import com.zcx.domain.vo.admission.AdmissionViews;
import com.zcx.domain.vo.closeout.CloseoutViews;
import com.zcx.mapper.admission.ActivityAdmissionMapper;
import com.zcx.mapper.closeout.MarketCloseoutMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.mapper.onsite.OnsiteMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.admission.ActivityAdmissionService;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** P-08 报名协议默认公示：批量预览/发布、未勾选拒绝公开、活动后边界拦截与商户随时单点撤回单测。 */
@ExtendWith(MockitoExtension.class)
class PublicationConsentAndBatchTest {

    @Mock private MarketCloseoutMapper mapper;
    @Mock private ActivityAdmissionMapper admissions;
    @Mock private FoodMarketMapper markets;
    @Mock private OnsiteMapper onsite;
    @Mock private MerchantCertificationQueryMapper merchants;
    @Mock private ActivityAdmissionService admission;
    @Mock private ScopeGuard scope;
    @Mock private IdempotencyGuard idempotency;
    @Mock private RequiredAuditService audits;
    @Mock private TodoService todos;
    @Mock private PostCommitSupportService notifications;

    private MarketCloseoutServiceImpl service;

    private static final String MARKET_REF = "mkt_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String ONSITE_CONSENTED = "ons_11111111111111111111111111111111";
    private static final String ONSITE_UNCONSENTED = "ons_22222222222222222222222222222222";
    private static final String APP_CONSENTED = "app_11111111111111111111111111111111";
    private static final String APP_UNCONSENTED = "app_22222222222222222222222222222222";
    private static final String PUB_REF = "pub_11111111111111111111111111111111";

    private static final SecurityPrincipal ORG_ADMIN =
            new SecurityPrincipal(10L, "acct_10101010101010101010101010101010", "fam_a");
    private static final SecurityPrincipal MERCHANT_A =
            new SecurityPrincipal(20L, "acct_20202020202020202020202020202020", "fam_m");
    private static final SecurityPrincipal MERCHANT_OTHER =
            new SecurityPrincipal(30L, "acct_30303030303030303030303030303030", "fam_o");

    @BeforeEach
    void setUp() {
        service = new MarketCloseoutServiceImpl(
                mapper, admissions, markets, onsite, merchants, admission,
                scope, idempotency, audits, todos, notifications,
                new ExternalRefGenerator(), new ObjectMapper());
    }

    @Test
    void stateGuardsRejectPublishedOverwriteRepeatedWithdrawalAndManualBatchReplacement() {
        FoodMarket market = activePublishedMarket("STARTED");
        OnsiteRecords.Participation site = participation(1L, ONSITE_CONSENTED, 11L, APP_CONSENTED, MERCHANT_A.accountId());
        CloseoutRecords.Publication pub = statePublication("PUBLISHED");
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(market);
        when(onsite.participation(ONSITE_CONSENTED, false)).thenReturn(site);
        when(mapper.byOnsite(ONSITE_CONSENTED)).thenReturn(pub); when(mapper.publication(PUB_REF)).thenReturn(pub);
        when(idempotency.begin(anyString(), anyString(), any())).thenReturn(new IdempotencyGuard.Decision("state", "a", "b", false, null));
        assertEquals(ErrorCode.PUBLICATION_CONFIRMATION_REQUIRED, assertThrows(BusinessException.class,
                () -> service.propose(ORG_ADMIN, ONSITE_CONSENTED, new CloseoutRequests.Publication(1L, null, "摊位", "不得覆盖公开"), "key")).getErrorCode());
        pub.setStateCode("WITHDRAWN");
        assertEquals(ErrorCode.PUBLICATION_CONFIRMATION_REQUIRED, assertThrows(BusinessException.class,
                () -> service.decide(ORG_ADMIN, PUB_REF, new CloseoutRequests.PublicationDecision(1L, "WITHDRAW", "不可重复"), "key")).getErrorCode());
        for (String state : List.of("PENDING", "WITHDRAWN")) {
            pub.setStateCode(state);
            assertEquals(ErrorCode.PUBLICATION_CONFIRMATION_REQUIRED, assertThrows(BusinessException.class,
                    () -> service.batchPublish(ORG_ADMIN, MARKET_REF, new CloseoutRequests.BatchPublish(List.of(ONSITE_CONSENTED), "不可覆盖手工决定"), "key")).getErrorCode());
        }
        pub.setStateCode("PUBLISHED"); market.setLifecycleStatus("FACT_ENDED");
        when(scope.resolveApprovedRole(MERCHANT_A.accountId())).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        assertEquals(ErrorCode.PUBLICATION_CONFIRMATION_REQUIRED, assertThrows(BusinessException.class,
                () -> service.merchantWithdraw(MERCHANT_A, PUB_REF, new CloseoutRequests.Command(1L, "跨期撤回"), "key")).getErrorCode());
        verify(mapper, org.mockito.Mockito.never()).updatePublication(any(), anyLong());
    }

    @Test
    void administrativeWithdrawalClearsMerchantConfirmation() {
        FoodMarket market = activePublishedMarket("STARTED");
        CloseoutRecords.Publication pub = statePublication("PUBLISHED");
        when(mapper.publication(PUB_REF)).thenReturn(pub);
        when(onsite.participation(ONSITE_CONSENTED, false)).thenReturn(participation(1L, ONSITE_CONSENTED, 11L, APP_CONSENTED, MERCHANT_A.accountId()));
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(market);
        when(idempotency.begin(anyString(), anyString(), any())).thenReturn(new IdempotencyGuard.Decision("state", "a", "b", false, null));
        when(scope.resolveApprovedRole(ORG_ADMIN.accountId())).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of()));
        when(mapper.updatePublication(any(), eq(1L))).thenReturn(1); when(mapper.insertPublicationHistory(any())).thenReturn(1);
        CloseoutViews.Publication result = service.decide(ORG_ADMIN, PUB_REF, new CloseoutRequests.PublicationDecision(1L, "WITHDRAW", "显式撤回"), "key").data();
        assertEquals("WITHDRAWN", result.stateCode()); assertFalse(result.merchantConfirmed()); assertEquals(2L, result.version());
    }

    private CloseoutRecords.Publication statePublication(String state) {
        CloseoutRecords.Publication pub = new CloseoutRecords.Publication();
        pub.setPublicationRef(PUB_REF); pub.setOnsiteRef(ONSITE_CONSENTED); pub.setMarketRef(MARKET_REF);
        pub.setMerchantAccountId(MERCHANT_A.accountId()); pub.setVersion(1L); pub.setPeriodCode("ACTIVE");
        pub.setStateCode(state); pub.setConsentSourceCode("MANUAL_CONFIRMATION"); pub.setMerchantConfirmed(true);
        return pub;
    }

    @Test
    void batchPreviewDistinguishesConsentedUnconsentedAndPostEventBoundary() {
        FoodMarket activeMarket = activePublishedMarket("STARTED");
        when(markets.selectByRef(MARKET_REF)).thenReturn(activeMarket);

        CloseoutRecords.AllocatedPublicationCandidate c1 = new CloseoutRecords.AllocatedPublicationCandidate();
        c1.setOnsiteId(1L);
        c1.setOnsiteRef(ONSITE_CONSENTED);
        c1.setApplicationId(11L);
        c1.setApplicationRef(APP_CONSENTED);
        c1.setMerchantRef("mer_11111111111111111111111111111111");
        c1.setBoothCode("A01");
        c1.setBoothLabel("A01 茶饮摊");
        c1.setConsentGranted(true);
        c1.setAllowMerchantName(true);
        c1.setAllowBoothName(true);
        c1.setAuthorizedMerchantDisplayName("西湖龙井茶铺");

        CloseoutRecords.AllocatedPublicationCandidate c2 = new CloseoutRecords.AllocatedPublicationCandidate();
        c2.setOnsiteId(2L);
        c2.setOnsiteRef(ONSITE_UNCONSENTED);
        c2.setApplicationId(12L);
        c2.setApplicationRef(APP_UNCONSENTED);
        c2.setMerchantRef("mer_22222222222222222222222222222222");
        c2.setBoothCode("A02");
        c2.setBoothLabel("A02 烘焙摊");
        c2.setConsentGranted(false);

        when(mapper.allocatedCandidates(MARKET_REF)).thenReturn(List.of(c1, c2));
        mockAllowDecisionReadOnly(11L, APP_CONSENTED);

        CloseoutViews.BatchPreview preview = service.batchPreview(ORG_ADMIN, MARKET_REF);
        assertEquals(2, preview.totalAllocated());
        assertEquals(1, preview.consentedCount());
        assertEquals(1, preview.unconsentedCount());
        assertEquals(1, preview.publishableCount());
        assertTrue(preview.items().get(0).eligibleForBatchPublish());
        assertEquals("西湖龙井茶铺", preview.items().get(0).previewMerchantDisplayName());
        assertEquals("A01 茶饮摊", preview.items().get(0).previewBoothDisplayName());
        assertFalse(preview.items().get(1).eligibleForBatchPublish());
        assertNull(preview.items().get(1).previewMerchantDisplayName());
        assertTrue(preview.items().get(1).ineligibleReason().contains("未勾选"));

        // 活动事实结束后：全部禁止沿用报名授权批量发布
        FoodMarket endedMarket = activePublishedMarket("FACT_ENDED");
        when(markets.selectByRef(MARKET_REF)).thenReturn(endedMarket);
        CloseoutViews.BatchPreview endedPreview = service.batchPreview(ORG_ADMIN, MARKET_REF);
        assertEquals(0, endedPreview.publishableCount());
        assertFalse(endedPreview.items().get(0).eligibleForBatchPublish());
        assertTrue(endedPreview.items().get(0).ineligibleReason().contains("事实结束"));
    }

    @Test
    void batchPublishPublishesConsentedAndRejectsUnconsentedOrEnded() {
        FoodMarket activeMarket = activePublishedMarket("STARTED");
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(activeMarket);
        when(idempotency.begin(anyString(), anyString(), any()))
                .thenReturn(new IdempotencyGuard.Decision("CLOSEOUT", "k".repeat(64), "f".repeat(64), false, null));
        when(scope.resolveApprovedRole(ORG_ADMIN.accountId()))
                .thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of()));

        OnsiteRecords.Participation site1 = participation(1L, ONSITE_CONSENTED, 11L, APP_CONSENTED, MERCHANT_A.accountId());
        OnsiteRecords.Allocation alloc1 = allocation(1L, "A01", "A01 茶饮摊");
        when(onsite.participation(ONSITE_CONSENTED, false)).thenReturn(site1);
        when(onsite.currentAllocation(1L)).thenReturn(alloc1);
        when(admission.checkBeforeExecution(ORG_ADMIN, APP_CONSENTED)).thenReturn(allowApplicationView(APP_CONSENTED));

        AdmissionRecords.PublicationConsent consent1 = new AdmissionRecords.PublicationConsent();
        consent1.setApplicationId(11L);
        consent1.setConsentGranted(true);
        consent1.setAllowMerchantName(true);
        consent1.setAllowBoothName(true);
        consent1.setAuthorizedMerchantDisplayName("西湖龙井茶铺");
        when(admissions.selectPublicationConsent(11L)).thenReturn(consent1);
        when(mapper.byOnsite(ONSITE_CONSENTED)).thenReturn(null);
        when(mapper.insertPublication(any())).thenReturn(1);
        when(mapper.insertPublicationHistory(any())).thenReturn(1);

        CloseoutViews.BatchPublishResult result = service.batchPublish(
                ORG_ADMIN, MARKET_REF,
                new CloseoutRequests.BatchPublish(List.of(ONSITE_CONSENTED), "按报名授权批量发布活动期摊位"),
                "idem-batch-1").data();
        assertEquals(1, result.publishedCount());
        assertEquals("PUBLISHED", result.publications().get(0).stateCode());
        assertEquals("APPLICATION_CONSENT", result.publications().get(0).consentSourceCode());
        assertEquals("西湖龙井茶铺", result.publications().get(0).merchantDisplayName());
        assertEquals("A01 茶饮摊", result.publications().get(0).boothDisplayName());

        // 未勾选授权的商户被强行传入批量发布 -> 拒绝 422042
        OnsiteRecords.Participation site2 = participation(2L, ONSITE_UNCONSENTED, 12L, APP_UNCONSENTED, MERCHANT_OTHER.accountId());
        OnsiteRecords.Allocation alloc2 = allocation(2L, "A02", "A02 烘焙摊");
        when(onsite.participation(ONSITE_UNCONSENTED, false)).thenReturn(site2);
        when(onsite.currentAllocation(2L)).thenReturn(alloc2);
        when(admission.checkBeforeExecution(ORG_ADMIN, APP_UNCONSENTED)).thenReturn(allowApplicationView(APP_UNCONSENTED));
        when(admissions.selectPublicationConsent(12L)).thenReturn(null);

        BusinessException unconsentedEx = assertThrows(BusinessException.class, () -> service.batchPublish(
                ORG_ADMIN, MARKET_REF,
                new CloseoutRequests.BatchPublish(List.of(ONSITE_UNCONSENTED), "试图公开未授权商户"),
                "idem-batch-2"));
        assertEquals(ErrorCode.PUBLICATION_CONFIRMATION_REQUIRED, unconsentedEx.getErrorCode());

        // 活动已结束 -> 拒绝批量发布 422042
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(activePublishedMarket("FACT_ENDED"));
        BusinessException endedEx = assertThrows(BusinessException.class, () -> service.batchPublish(
                ORG_ADMIN, MARKET_REF,
                new CloseoutRequests.BatchPublish(List.of(ONSITE_CONSENTED), "活动后尝试批量发布"),
                "idem-batch-3"));
        assertEquals(ErrorCode.PUBLICATION_CONFIRMATION_REQUIRED, endedEx.getErrorCode());
    }

    @Test
    void merchantSinglePointWithdrawTakesOfflineAndRevokesConsent() {
        FoodMarket activeMarket = activePublishedMarket("STARTED");
        OnsiteRecords.Participation site1 = participation(1L, ONSITE_CONSENTED, 11L, APP_CONSENTED, MERCHANT_A.accountId());
        CloseoutRecords.Publication pub = new CloseoutRecords.Publication();
        pub.setPublicationRef(PUB_REF);
        pub.setOnsiteId(1L);
        pub.setOnsiteRef(ONSITE_CONSENTED);
        pub.setApplicationId(11L);
        pub.setApplicationRef(APP_CONSENTED);
        pub.setMarketRef(MARKET_REF);
        pub.setMerchantAccountId(MERCHANT_A.accountId());
        pub.setPeriodCode("ACTIVE");
        pub.setStateCode("PUBLISHED");
        pub.setMerchantDisplayName("西湖龙井茶铺");
        pub.setBoothDisplayName("A01 茶饮摊");
        pub.setBasisSummary("批量公示");
        pub.setMerchantConfirmed(true);
        pub.setConsentSourceCode("APPLICATION_CONSENT");
        pub.setVersion(1L);

        AdmissionRecords.PublicationConsent consent = new AdmissionRecords.PublicationConsent();
        consent.setApplicationId(11L);
        consent.setConsentGranted(true);
        consent.setVersion(1L);

        when(scope.resolveApprovedRole(MERCHANT_A.accountId()))
                .thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        when(mapper.publication(PUB_REF)).thenReturn(pub);
        when(onsite.participation(ONSITE_CONSENTED, false)).thenReturn(site1);
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(activeMarket);
        when(idempotency.begin(anyString(), anyString(), any()))
                .thenReturn(new IdempotencyGuard.Decision("CLOSEOUT", "k".repeat(64), "f".repeat(64), false, null));
        when(mapper.updatePublication(any(), eq(1L))).thenReturn(1);
        when(admissions.selectPublicationConsent(11L)).thenReturn(consent);
        when(admissions.withdrawPublicationConsent(eq(11L), eq("商户临时希望下线展示"), any())).thenReturn(1);
        when(mapper.insertPublicationHistory(any())).thenReturn(1);
        when(admissions.organizerAdmin(eq(100L), any())).thenReturn(ORG_ADMIN.accountId());

        CloseoutViews.Publication withdrawn = service.merchantWithdraw(
                MERCHANT_A, PUB_REF, new CloseoutRequests.Command(1L, "商户临时希望下线展示"), "idem-wd-1").data();
        assertEquals("WITHDRAWN", withdrawn.stateCode());
        assertFalse(withdrawn.merchantConfirmed());
        verify(admissions).withdrawPublicationConsent(eq(11L), eq("商户临时希望下线展示"), any());

        // 跨商户撤回 -> 中性 404
        when(scope.resolveApprovedRole(MERCHANT_OTHER.accountId()))
                .thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        BusinessException crossEx = assertThrows(BusinessException.class, () -> service.merchantWithdraw(
                MERCHANT_OTHER, PUB_REF, new CloseoutRequests.Command(1L, "越权撤回"), "idem-wd-2"));
        assertEquals(ErrorCode.FORBIDDEN_OR_NOT_FOUND, crossEx.getErrorCode());

        // 非商户角色 -> 403
        when(scope.resolveApprovedRole(ORG_ADMIN.accountId()))
                .thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of()));
        BusinessException roleEx = assertThrows(BusinessException.class, () -> service.merchantWithdraw(
                ORG_ADMIN, PUB_REF, new CloseoutRequests.Command(1L, "主办方走商户通道"), "idem-wd-3"));
        assertEquals(ErrorCode.FORBIDDEN, roleEx.getErrorCode());
    }

    @Test
    void consentRevocationFromAdmissionFormWithdrawsActivePublicationAndBlocksRepublish() {
        FoodMarket activeMarket = activePublishedMarket("STARTED");
        OnsiteRecords.Participation site1 = participation(1L, ONSITE_CONSENTED, 11L, APP_CONSENTED, MERCHANT_A.accountId());
        CloseoutRecords.Publication pub = new CloseoutRecords.Publication();
        pub.setPublicationRef(PUB_REF);
        pub.setOnsiteId(1L);
        pub.setOnsiteRef(ONSITE_CONSENTED);
        pub.setApplicationId(11L);
        pub.setApplicationRef(APP_CONSENTED);
        pub.setMarketRef(MARKET_REF);
        pub.setMerchantAccountId(MERCHANT_A.accountId());
        pub.setPeriodCode("ACTIVE");
        pub.setStateCode("PUBLISHED");
        pub.setMerchantDisplayName("西湖龙井茶铺");
        pub.setBoothDisplayName("A01 茶饮摊");
        pub.setBasisSummary("批量公示");
        pub.setMerchantConfirmed(true);
        pub.setConsentSourceCode("APPLICATION_CONSENT");
        pub.setVersion(1L);

        when(onsite.byApplication(11L)).thenReturn(site1);
        when(mapper.byOnsite(ONSITE_CONSENTED)).thenReturn(pub);
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(activeMarket);
        when(scope.resolveApprovedRole(MERCHANT_A.accountId()))
                .thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        when(mapper.updatePublication(any(), eq(1L))).thenReturn(1);
        when(mapper.insertPublicationHistory(any())).thenReturn(1);
        when(admissions.organizerAdmin(eq(100L), any())).thenReturn(ORG_ADMIN.accountId());

        service.withdrawPublicationForConsentRevocation(
                MERCHANT_A, 11L, "商户在提交或更新报名资料时选择不公开展示", true);

        ArgumentCaptor<CloseoutRecords.Publication> pubCaptor = ArgumentCaptor.forClass(CloseoutRecords.Publication.class);
        verify(mapper).updatePublication(pubCaptor.capture(), eq(1L));
        assertEquals("WITHDRAWN", pubCaptor.getValue().getStateCode());
        assertFalse(pubCaptor.getValue().isMerchantConfirmed());
        assertEquals(2L, pubCaptor.getValue().getVersion());
        verify(mapper).insertPublicationHistory(any());
        verify(audits).record(any());
        verify(mapper).settlePublicationTodos(PUB_REF, MERCHANT_A.accountId());

        // 取消授权后主办方试图再次批量发布 -> 422042 拦截
        when(idempotency.begin(anyString(), anyString(), any()))
                .thenReturn(new IdempotencyGuard.Decision("CLOSEOUT", "k".repeat(64), "f".repeat(64), false, null));
        when(onsite.participation(ONSITE_CONSENTED, false)).thenReturn(site1);

        BusinessException repubEx = assertThrows(BusinessException.class, () -> service.batchPublish(
                ORG_ADMIN, MARKET_REF,
                new CloseoutRequests.BatchPublish(List.of(ONSITE_CONSENTED), "取消授权后尝试重发"),
                "idem-repub-after-form-cancel"));
        assertEquals(ErrorCode.PUBLICATION_CONFIRMATION_REQUIRED, repubEx.getErrorCode());
    }

    @Test
    void consentRevocationBeforePublicationAndManualOrPostEventAreProtected() {
        // 1) 未分摊位（未公开前）取消授权 -> 正常返回不报错
        when(onsite.byApplication(11L)).thenReturn(null);
        service.withdrawPublicationForConsentRevocation(MERCHANT_A, 11L, "未公开前取消", true);
        verify(mapper, never()).updatePublication(any(), anyLong());

        // 2) 未曾勾选报名授权且存在独立手工确认公开 -> 不误撤独立手工确认
        OnsiteRecords.Participation site1 = participation(1L, ONSITE_CONSENTED, 11L, APP_CONSENTED, MERCHANT_A.accountId());
        CloseoutRecords.Publication manualPub = new CloseoutRecords.Publication();
        manualPub.setPublicationRef(PUB_REF);
        manualPub.setOnsiteRef(ONSITE_CONSENTED);
        manualPub.setPeriodCode("ACTIVE");
        manualPub.setStateCode("PUBLISHED");
        manualPub.setConsentSourceCode("MANUAL_CONFIRMATION");
        when(onsite.byApplication(11L)).thenReturn(site1);
        when(mapper.byOnsite(ONSITE_CONSENTED)).thenReturn(manualPub);
        service.withdrawPublicationForConsentRevocation(MERCHANT_A, 11L, "未勾选状态提交更新", false);
        verify(mapper, never()).updatePublication(any(), anyLong());

        // 3) 活动后独立确认公开（POST_EVENT） -> 不受报名表单撤回误触
        manualPub.setPeriodCode("POST_EVENT");
        manualPub.setConsentSourceCode("MANUAL_CONFIRMATION");
        service.withdrawPublicationForConsentRevocation(MERCHANT_A, 11L, "活动后不影响独立续公开", true);
        verify(mapper, never()).updatePublication(any(), anyLong());
    }

    @Test
    void publicParticipationsSqlExcludesRevokedApplicationConsentWhilePreservingManualAndPostEvent() throws Exception {
        String xml = Files.readString(Path.of("src/main/resources/mapper/closeout/MarketCloseoutMapper.xml"));
        assertTrue(xml.contains("LEFT JOIN activity_application_publication_consent c ON c.application_id=s.application_id"));
        assertTrue(xml.contains("p.consent_source_code!='APPLICATION_CONSENT'"));
        assertTrue(xml.contains("c.consent_granted=1 AND c.withdrawn_at IS NULL"));
        assertTrue(xml.contains("m.lifecycle_status IN ('FACT_ENDED','TERMINATED') AND p.period_code='POST_EVENT'"));
    }

    private FoodMarket activePublishedMarket(String lifecycle) {
        FoodMarket m = new FoodMarket();
        m.setId(500L);
        m.setOrganizerId(100L);
        m.setMarketRef(MARKET_REF);
        m.setLifecycleStatus(lifecycle);
        m.setPublicStatus("PUBLISHED");
        return m;
    }

    private OnsiteRecords.Participation participation(Long onsiteId, String onsiteRef, Long appId, String appRef, Long accountId) {
        OnsiteRecords.Participation p = new OnsiteRecords.Participation();
        p.setId(onsiteId);
        p.setOnsiteRef(onsiteRef);
        p.setApplicationId(appId);
        p.setApplicationRef(appRef);
        p.setMarketId(500L);
        p.setMarketRef(MARKET_REF);
        p.setMerchantAccountId(accountId);
        return p;
    }

    private OnsiteRecords.Allocation allocation(Long onsiteId, String code, String label) {
        OnsiteRecords.Allocation a = new OnsiteRecords.Allocation();
        a.setOnsiteId(onsiteId);
        a.setBoothCode(code);
        a.setBoothLabel(label);
        a.setCurrentMarker(true);
        return a;
    }

    private void mockAllowDecisionReadOnly(Long appId, String appRef) {
        AdmissionRecords.Application app = new AdmissionRecords.Application();
        app.setId(appId);
        app.setApplicationRef(appRef);
        app.setStatusCode("DECIDED");
        app.setReassessmentCode("CLEAR");
        AdmissionRecords.Decision dec = new AdmissionRecords.Decision();
        dec.setCurrentMarker(true);
        dec.setConclusionCode("ALLOW");
        dec.setEffectStatusCode("CURRENT");
        when(admissions.selectApplication(appRef, false)).thenReturn(app);
        when(admissions.decisions(appId)).thenReturn(List.of(dec));
    }

    private AdmissionViews.Application allowApplicationView(String appRef) {
        AdmissionViews.Decision dec = new AdmissionViews.Decision(
                "dec_11111111111111111111111111111111", "ALLOW", "CURRENT", null, "允许", "asg_1", LocalDateTime.now());
        return new AdmissionViews.Application(
                appRef, MARKET_REF, "mer_11111111111111111111111111111111", "FIXED_FOOD_MERCHANT",
                "DECIDED", "CLEAR", 1L, 1L, 1L, true, false, false, null, LocalDateTime.now(),
                null, null, List.of(), List.of(), List.of(), List.of(dec), null);
    }
}
