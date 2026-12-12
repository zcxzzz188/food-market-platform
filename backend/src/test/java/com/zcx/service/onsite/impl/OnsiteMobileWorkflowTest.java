package com.zcx.service.onsite.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.onsite.OnsiteRequests;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.onsite.OnsiteRecords.*;
import com.zcx.domain.vo.onsite.OnsiteViews;
import com.zcx.mapper.admission.ActivityAdmissionMapper;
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
import com.zcx.service.objectstorage.PrivateObjectStore;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** P-06 + P-05 回归测试：免强制全局整改期限策略、管理员边界仍生效、扫码定位声明、活动前入场提醒与临期催办。 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OnsiteMobileWorkflowTest {

    @Mock private OnsiteMapper mapper;
    @Mock private ActivityAdmissionMapper admissions;
    @Mock private ActivityAdmissionService admissionService;
    @Mock private FoodMarketMapper markets;
    @Mock private MerchantCertificationQueryMapper merchants;
    @Mock private ScopeGuard scope;
    @Mock private IdempotencyGuard idempotency;
    @Mock private RequiredAuditService audits;
    @Mock private TodoService todos;
    @Mock private PostCommitSupportService notifications;
    @Mock private ObjectProvider<PrivateObjectStore> objects;

    private OnsiteServiceImpl service;

    private static final String MARKET_REF = "mkt_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String ONSITE_REF = "ons_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    private static final String INSP_REF = "insp_cccccccccccccccccccccccccccccccc";
    private static final String RECT_REF = "rect_dddddddddddddddddddddddddddddddd";
    private static final SecurityPrincipal STAFF =
            new SecurityPrincipal(30L, "acct_30303030303030303030303030303030", "fam_s");

    @BeforeEach
    void setUp() {
        service = new OnsiteServiceImpl(
                mapper, admissions, admissionService, markets, merchants, scope, idempotency,
                new ExternalRefGenerator(), audits, todos, notifications, objects,
                new ObjectMapper().findAndRegisterModules());
        when(scope.resolveApprovedRole(STAFF.accountId()))
                .thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_STAFF, List.of(), List.of()));
        when(idempotency.begin(anyString(), anyString(), any()))
                .thenReturn(new IdempotencyGuard.Decision("onsite", "a".repeat(64), "b".repeat(64), false, null));
    }

    @Test
    void terminalMarketAndCloseoutRejectPolicyWritesBeforeMutation() {
        FoodMarket market = new FoodMarket(); market.setMarketRef(MARKET_REF); market.setLifecycleStatus("STARTED");
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(market);
        OnsiteRequests.DeadlinePolicy request = new OnsiteRequests.DeadlinePolicy(0L, LocalDateTime.now(ZoneOffset.UTC).plusHours(1), "状态机边界");
        for (String state : List.of("NORMAL_COMPLETED", "MINIMAL_ARCHIVED")) {
            when(mapper.closeoutState(MARKET_REF)).thenReturn(state);
            BusinessException failure = assertThrows(BusinessException.class, () -> service.setPolicy(STAFF, MARKET_REF, request, "state-key"));
            assertEquals("ONSITE_NOT_ALLOWED", failure.getErrorCode().name());
        }
        for (String state : List.of("FACT_ENDED", "TERMINATED", "CANCELED")) {
            market.setLifecycleStatus(state);
            assertEquals("ONSITE_NOT_ALLOWED", assertThrows(BusinessException.class,
                    () -> service.setPolicy(STAFF, MARKET_REF, request, "state-key")).getErrorCode().name());
        }
        verify(mapper, never()).insertPolicy(any()); verify(mapper, never()).updatePolicy(any(), any());
        verifyNoInteractions(audits, notifications);
    }

    @Test
    void attendedReleaseAndPausedOfflineAttendanceAreRejectedBeforeMutation() {
        FoodMarket market = new FoodMarket(); market.setLifecycleStatus("STARTED");
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(market);
        Participation site = new Participation(); site.setId(1L); site.setOnsiteRef(ONSITE_REF); site.setMarketRef(MARKET_REF);
        site.setVersion(0L); site.setAttended(true); site.setAttendanceStatus("CHECKED_IN");
        when(mapper.participation(eq(ONSITE_REF), anyBoolean())).thenReturn(site);
        when(mapper.currentAllocation(1L)).thenReturn(new Allocation());
        assertEquals("ONSITE_NOT_ALLOWED", assertThrows(BusinessException.class,
                () -> service.release(STAFF, ONSITE_REF, new OnsiteRequests.Command(0L, "已到场"), "state-key")).getErrorCode().name());
        site.setAttended(false); site.setAttendanceStatus("PAUSED_QUALIFICATION");
        for (String kind : List.of("MANUAL_MISSING", "OFFLINE_PENDING")) {
            assertEquals("ONSITE_NOT_ALLOWED", assertThrows(BusinessException.class,
                    () -> service.attend(STAFF, ONSITE_REF, new OnsiteRequests.Attendance(0L, kind,
                            LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1), "暂停资格不得绕过"), "state-key")).getErrorCode().name());
        }
        verify(mapper, never()).retireAllocation(any()); verify(mapper, never()).updateParticipation(any(), any());
    }

    @Test
    void rectifySucceedsWithoutGlobalDeadlinePolicyAndStillEnforcesAdminPolicyWhenConfigured() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        FoodMarket market = new FoodMarket();
        market.setId(10L);
        market.setOrganizerId(1L);
        market.setMarketRef(MARKET_REF);
        market.setDisplayName("金东冬日美食集");
        market.setLifecycleStatus("STARTED");
        market.setPlannedStartAt(now.minusHours(1));
        market.setPlannedEndAt(now.plusHours(6));

        Participation site = baseSite(market);
        Inspection inspection = new Inspection();
        inspection.setId(55L);
        inspection.setInspectionRef(INSP_REF);
        inspection.setOnsiteId(site.getId());
        inspection.setOnsiteRef(ONSITE_REF);
        inspection.setOutcomeCode("ABNORMAL");

        when(scope.requireMarketAccess(STAFF, MARKET_REF, "ONSITE_OPERATION_ASSIST"))
                .thenReturn(new ScopeGuard.MarketScope(null, null, market, null, null));
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(market);
        when(markets.selectByRef(MARKET_REF)).thenReturn(market);
        when(mapper.inspection(INSP_REF)).thenReturn(inspection);
        when(mapper.participation(ONSITE_REF, false)).thenReturn(site);
        when(mapper.participation(ONSITE_REF, true)).thenReturn(site);
        when(mapper.policy(MARKET_REF, true)).thenReturn(null);
        when(mapper.insertRectification(any())).thenReturn(1);
        when(mapper.insertFact(any())).thenReturn(1);
        when(mapper.updateParticipation(any(), anyLong())).thenReturn(1);
        when(mapper.rectification(anyString(), eq(true))).thenAnswer(inv -> {
            Rectification r = new Rectification();
            r.setId(88L);
            r.setRectificationRef(inv.getArgument(0));
            r.setInspectionRef(INSP_REF);
            r.setOnsiteRef(ONSITE_REF);
            r.setStateCode("WAITING_MERCHANT");
            r.setRequirementSummary("加盖熟食防尘罩");
            r.setEvidenceRequired(true);
            r.setEvidenceComplete(false);
            r.setDueAt(now.plusHours(1));
            r.setVersion(0L);
            return r;
        });

        // 1. 未配全局 onsite_deadline_policy 时，选相对时限 1 小时（在闭市前）直接下达成功
        OnsiteViews.Rectification created = service.rectify(STAFF, INSP_REF,
                new OnsiteRequests.Rectification(2L, "加盖熟食防尘罩", true, now.plusHours(1), "1H"), "idem-1").data();
        assertEquals("WAITING_MERCHANT", created.stateCode());
        verify(notifications).schedule(any());

        // 2. 若超过活动计划闭市时间（未配全局边界时），仍被拒绝
        site.setVersion(3L);
        BusinessException beyondClose = assertThrows(BusinessException.class, () -> service.rectify(STAFF, INSP_REF,
                new OnsiteRequests.Rectification(3L, "延后到明天", true, now.plusHours(12), "CUSTOM"), "idem-2"));
        assertEquals("ONSITE_DEADLINE_REQUIRED", beyondClose.getErrorCode().name());

        // 3. 若管理员已配置更紧的 onsite_deadline_policy（如仅允许 30 分钟内），则严格守住管理员边界
        Policy strictPolicy = new Policy();
        strictPolicy.setMarketRef(MARKET_REF);
        strictPolicy.setDeadlineLimitAt(now.plusMinutes(30));
        when(mapper.policy(MARKET_REF, true)).thenReturn(strictPolicy);
        BusinessException beyondAdminPolicy = assertThrows(BusinessException.class, () -> service.rectify(STAFF, INSP_REF,
                new OnsiteRequests.Rectification(3L, "尝试超管理员边界", true, now.plusHours(1), "1H"), "idem-3"));
        assertEquals("ONSITE_DEADLINE_REQUIRED", beyondAdminPolicy.getErrorCode().name());
    }

    @Test
    void lookupParsesCheckinCodeAndReturnsServerVerificationNotice() {
        FoodMarket market = new FoodMarket();
        market.setId(10L);
        market.setMarketRef(MARKET_REF);
        market.setLifecycleStatus("STARTED");
        Participation site = baseSite(market);

        when(scope.requireMarketAccess(STAFF, MARKET_REF, "ONSITE_OPERATION_ASSIST"))
                .thenReturn(new ScopeGuard.MarketScope(null, null, market, null, null));
        when(mapper.lookupParticipation(10L, ONSITE_REF, ONSITE_REF)).thenReturn(site);

        OnsiteViews.LookupResult result = service.lookup(STAFF, MARKET_REF, "ONS:" + ONSITE_REF);
        assertTrue(result.matched());
        assertEquals("CHECKIN_CODE", result.matchedBy());
        assertNotNull(result.serverVerifiedAt());
        assertTrue(result.notice().contains("不取代到场状态与服务端当前资格实时核对"));
        assertEquals("桂花糖水铺", result.participation().merchantName());
        assertEquals("ONS:" + ONSITE_REF, result.participation().checkinCode());
    }

    @Test
    void entryReminderAndDueReminderSendTargetedNotifications() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        FoodMarket market = new FoodMarket();
        market.setId(10L);
        market.setOrganizerId(1L);
        market.setMarketRef(MARKET_REF);
        market.setDisplayName("金东冬日美食集");
        market.setVenueSummary("多湖中央公园广场");
        market.setLifecycleStatus("READY_TO_START");
        market.setPlannedStartAt(now.plusHours(2));
        market.setPlannedEndAt(now.plusHours(10));

        Participation eligible = baseSite(market);
        eligible.setAttended(false);
        Participation alreadyAttended = baseSite(market);
        alreadyAttended.setOnsiteRef("ons_11111111111111111111111111111111");
        alreadyAttended.setAttended(true);

        when(scope.requireMarketAccess(STAFF, MARKET_REF, "ONSITE_OPERATION_ASSIST"))
                .thenReturn(new ScopeGuard.MarketScope(null, null, market, null, null));
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(market);
        when(mapper.participations(10L)).thenReturn(List.of(eligible, alreadyAttended));

        OnsiteViews.ReminderBatchResult batch = service.sendEntryReminders(
                STAFF, MARKET_REF, new OnsiteRequests.ReminderRequest("请提前 30 分钟到东门卸货"), "idem-entry-1").data();
        assertEquals(1, batch.sentCount());
        assertEquals(1, batch.skippedCount());
        assertEquals(List.of(ONSITE_REF), batch.targetOnsiteRefs());

        Rectification rect = new Rectification();
        rect.setId(99L);
        rect.setRectificationRef(RECT_REF);
        rect.setOnsiteRef(ONSITE_REF);
        rect.setStateCode("WAITING_MERCHANT");
        rect.setRequirementSummary("台面生熟分开");
        rect.setDueAt(now.plusMinutes(25));
        rect.setVersion(0L);
        when(mapper.rectification(RECT_REF, false)).thenReturn(rect);
        when(mapper.rectification(RECT_REF, true)).thenReturn(rect);
        when(mapper.participation(ONSITE_REF, false)).thenReturn(eligible);
        when(mapper.participation(ONSITE_REF, true)).thenReturn(eligible);

        OnsiteViews.DueReminderResult dueRes = service.sendDueReminder(
                STAFF, RECT_REF, new OnsiteRequests.ReminderRequest("临近截止请尽快上传照片"), "idem-due-1").data();
        assertFalse(dueRes.overdue());
        assertTrue(dueRes.remainingMinutes() <= 25 && dueRes.remainingMinutes() >= 20);
        assertTrue(dueRes.noticeSummary().contains("B08"));
        verify(notifications, times(2)).schedule(any());
    }

    @Test
    void chineseSearchAndLookupSkipAsciiRefBranchesWhileAsciiSearchPreservesRefMatching() throws Exception {
        FoodMarket market = new FoodMarket();
        market.setId(10L);
        market.setMarketRef(MARKET_REF);
        market.setLifecycleStatus("STARTED");
        Participation site = baseSite(market);

        when(scope.requireMarketAccess(STAFF, MARKET_REF, "ONSITE_OPERATION_ASSIST"))
                .thenReturn(new ScopeGuard.MarketScope(null, null, market, null, null));
        when(mapper.participationsFiltered(10L, "桂花糖水", null, null)).thenReturn(List.of(site));
        when(mapper.participationsFiltered(10L, "B08", "B08", null)).thenReturn(List.of(site));
        when(mapper.lookupParticipation(10L, "桂花糖水", null)).thenReturn(site);
        when(mapper.lookupParticipation(10L, "B08", "B08")).thenReturn(site);

        OnsiteViews.Page<OnsiteViews.Participation> zhPage = service.list(
                STAFF, MARKET_REF, new OnsiteRequests.ParticipationQuery(1, 20, " 桂花糖水 ", null));
        assertEquals(1, zhPage.total());
        assertEquals("桂花糖水铺", zhPage.records().get(0).merchantName());
        verify(mapper).participationsFiltered(10L, "桂花糖水", null, null);

        OnsiteViews.Page<OnsiteViews.Participation> asciiPage = service.list(
                STAFF, MARKET_REF, new OnsiteRequests.ParticipationQuery(1, 20, "B08", null));
        assertEquals(1, asciiPage.total());
        verify(mapper).participationsFiltered(10L, "B08", "B08", null);

        OnsiteViews.LookupResult zhLookup = service.lookup(STAFF, MARKET_REF, "桂花糖水");
        assertTrue(zhLookup.matched());
        assertEquals("KEYWORD", zhLookup.matchedBy());
        verify(mapper).lookupParticipation(10L, "桂花糖水", null);

        OnsiteViews.LookupResult asciiLookup = service.lookup(STAFF, MARKET_REF, "B08");
        assertTrue(asciiLookup.matched());
        assertEquals("BOOTH_CODE", asciiLookup.matchedBy());
        verify(mapper).lookupParticipation(10L, "B08", "B08");

        // 校验 Mapper XML 不再把非 ASCII 参数直接用于 ascii_bin 引用列，杜绝 MySQL 1267 字符集冲突
        try (var stream = getClass().getClassLoader().getResourceAsStream("mapper/onsite/OnsiteMapper.xml")) {
            assertNotNull(stream);
            String xml = new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertFalse(xml.contains("mer.merchant_ref LIKE CONCAT('%', #{keyword}, '%')"));
            assertFalse(xml.contains("s.onsite_ref LIKE CONCAT('%', #{keyword}, '%')"));
            assertFalse(xml.contains("s.onsite_ref = #{code}"));
            assertFalse(xml.contains("a.application_ref = #{code}"));
            assertFalse(xml.contains("mer.merchant_ref = #{code}"));
            assertTrue(xml.contains("asciiKeyword != null"));
            assertTrue(xml.contains("asciiCode != null"));
        }
    }

    private Participation baseSite(FoodMarket market) {
        Participation site = new Participation();
        site.setId(101L);
        site.setOnsiteRef(ONSITE_REF);
        site.setApplicationRef("app_11111111111111111111111111111111");
        site.setMarketId(market.getId());
        site.setMarketRef(market.getMarketRef());
        site.setMarketLifecycleStatus(market.getLifecycleStatus());
        site.setMarketDisplayName(market.getDisplayName());
        site.setMarketPlannedEndAt(market.getPlannedEndAt());
        site.setOrganizerId(1L);
        site.setMerchantRef("mer_11111111111111111111111111111111");
        site.setMerchantAccountId(40L);
        site.setMerchantName("桂花糖水铺");
        site.setAllocationStatus("ASSIGNED");
        site.setAttendanceStatus("CHECKED_IN");
        site.setOperatingDisposition("UNDETERMINED");
        site.setAttended(true);
        site.setQualificationBlocked(false);
        site.setBasisReason("CLEAR");
        site.setVersion(2L);
        Allocation alloc = new Allocation();
        alloc.setAllocationRef("alc_11111111111111111111111111111111");
        alloc.setBoothRef("bth_11111111111111111111111111111111");
        alloc.setBoothCode("B08");
        alloc.setBoothLabel("B08 桂花糖水摊");
        site.setAllocation(alloc);
        return site;
    }
}
